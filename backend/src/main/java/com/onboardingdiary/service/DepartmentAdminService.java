package com.onboardingdiary.service;

import com.onboardingdiary.domain.Department;
import com.onboardingdiary.dto.AdminDepartmentResponse;
import com.onboardingdiary.dto.CreateDepartmentRequest;
import com.onboardingdiary.dto.PageResponse;
import com.onboardingdiary.dto.PaginationUtils;
import com.onboardingdiary.dto.UpdateDepartmentRequest;
import com.onboardingdiary.exception.ConflictException;
import com.onboardingdiary.exception.NotFoundException;
import com.onboardingdiary.repository.DepartmentRepository;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class DepartmentAdminService {

    private static final Set<String> SORT_FIELDS = Set.of("name", "code", "createdAt", "updatedAt");

    private final DepartmentRepository departmentRepository;

    @Transactional(readOnly = true)
    public PageResponse<AdminDepartmentResponse> list(String query, Boolean active, Pageable pageable) {
        Pageable sanitized = PaginationUtils.sanitize(pageable, SORT_FIELDS, Sort.by(Sort.Direction.ASC, "name"));
        Specification<Department> spec = (root, cq, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            String pattern = ReferenceDataSupport.likePattern(query);
            if (pattern != null) {
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("name")), pattern, '\\'),
                        cb.like(cb.lower(root.get("code")), pattern, '\\')
                ));
            }
            if (active != null) {
                predicates.add(cb.equal(root.get("active"), active));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
        Page<Department> page = departmentRepository.findAll(spec, sanitized);
        Map<UUID, Long> userCounts = new HashMap<>();
        if (page.hasContent()) {
            for (Object[] row : departmentRepository.countUsersByDepartment(page.map(Department::getId).getContent())) {
                userCounts.put((UUID) row[0], (Long) row[1]);
            }
        }
        return PageResponse.from(page.map(d -> toResponse(d, userCounts.getOrDefault(d.getId(), 0L))));
    }

    @CacheEvict(value = {ReferenceDataService.DEPARTMENTS_CACHE, ReferenceDataService.TASK_CATEGORIES_CACHE}, allEntries = true)
    @Transactional
    public AdminDepartmentResponse create(CreateDepartmentRequest request) {
        String code = request.code().trim();
        String name = request.name().trim();
        if (departmentRepository.existsByCodeIgnoreCase(code)) {
            throw new ConflictException("DUPLICATE_CODE", "A department with this code already exists.");
        }
        requireUniqueName(name, null);
        Department department = new Department();
        department.setCode(code);
        department.setName(name);
        department.refreshNameKey();
        department.setActive(true);
        return toResponse(saveMappingDuplicates(department), 0L);
    }

    @CacheEvict(value = {ReferenceDataService.DEPARTMENTS_CACHE, ReferenceDataService.TASK_CATEGORIES_CACHE}, allEntries = true)
    @Transactional
    public AdminDepartmentResponse update(UUID id, UpdateDepartmentRequest request) {
        Department department = find(id);
        ReferenceDataSupport.requireVersion(department.getVersion(), request.version());
        String name = request.name().trim();
        requireUniqueName(name, id);
        department.setName(name);
        department.refreshNameKey();
        return toResponse(saveMappingDuplicates(department));
    }

    @CacheEvict(value = {ReferenceDataService.DEPARTMENTS_CACHE, ReferenceDataService.TASK_CATEGORIES_CACHE}, allEntries = true)
    @Transactional
    public AdminDepartmentResponse setActive(UUID id, boolean active) {
        Department department = find(id);
        department.setActive(active);
        return toResponse(departmentRepository.saveAndFlush(department));
    }

    @CacheEvict(value = {ReferenceDataService.DEPARTMENTS_CACHE, ReferenceDataService.TASK_CATEGORIES_CACHE}, allEntries = true)
    @Transactional
    public void delete(UUID id) {
        Department department = departmentRepository.findByIdForUpdate(id).orElseThrow(DepartmentAdminService::notFound);
        if (departmentRepository.isInUse(id).orElse(false)) {
            throw ReferenceDataSupport.inUse("This department is in use. Deactivate it instead.");
        }
        try {
            departmentRepository.delete(department);
            departmentRepository.flush();
        } catch (DataIntegrityViolationException e) {
            throw ReferenceDataSupport.inUse("This department is in use. Deactivate it instead.");
        }
    }

    private void requireUniqueName(String name, UUID excludeId) {
        boolean taken = departmentRepository.findByNameIgnoreCase(name).stream()
                .anyMatch(d -> !d.getId().equals(excludeId));
        if (taken) {
            throw new ConflictException("DUPLICATE_NAME", "A department with this name already exists.");
        }
    }

    private Department saveMappingDuplicates(Department department) {
        try {
            return departmentRepository.saveAndFlush(department);
        } catch (DataIntegrityViolationException e) {
            if (ReferenceDataSupport.violates(e, "uk_departments_code")) {
                throw new ConflictException("DUPLICATE_CODE", "A department with this code already exists.");
            }
            throw new ConflictException("DUPLICATE_NAME", "A department with this name already exists.");
        }
    }

    private Department find(UUID id) {
        return departmentRepository.findById(id).orElseThrow(DepartmentAdminService::notFound);
    }

    private AdminDepartmentResponse toResponse(Department d) {
        long users = departmentRepository.countUsersByDepartment(List.of(d.getId())).stream()
                .findFirst().map(row -> (Long) row[1]).orElse(0L);
        return toResponse(d, users);
    }

    private AdminDepartmentResponse toResponse(Department d, long userCount) {
        boolean inUse = userCount > 0 || departmentRepository.isInUse(d.getId()).orElse(false);
        return new AdminDepartmentResponse(d.getId(), d.getCode(), d.getName(), d.isActive(), userCount, inUse,
                d.getVersion(), d.getUpdatedAt());
    }

    private static NotFoundException notFound() {
        return new NotFoundException("DEPARTMENT_NOT_FOUND", "Department not found.");
    }
}
