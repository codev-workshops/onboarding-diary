package com.onboardingdiary.service;

import com.onboardingdiary.domain.Department;
import com.onboardingdiary.domain.TaskCategory;
import com.onboardingdiary.dto.AdminTaskCategoryResponse;
import com.onboardingdiary.dto.CreateTaskCategoryRequest;
import com.onboardingdiary.dto.PageResponse;
import com.onboardingdiary.dto.PaginationUtils;
import com.onboardingdiary.dto.UpdateTaskCategoryRequest;
import com.onboardingdiary.exception.BadRequestException;
import com.onboardingdiary.exception.ConflictException;
import com.onboardingdiary.exception.NotFoundException;
import com.onboardingdiary.repository.ChecklistItemRepository;
import com.onboardingdiary.repository.DepartmentRepository;
import com.onboardingdiary.repository.TaskCategoryRepository;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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
public class TaskCategoryAdminService {

    private static final Set<String> SORT_FIELDS = Set.of("name", "code", "createdAt", "updatedAt");
    private static final String IN_USE = "This category is used by tasks. Deactivate it instead.";

    private final TaskCategoryRepository taskCategoryRepository;
    private final ChecklistItemRepository checklistItemRepository;
    private final DepartmentRepository departmentRepository;

    @Transactional(readOnly = true)
    public PageResponse<AdminTaskCategoryResponse> list(String query, UUID departmentId, Boolean global, Boolean active,
                                                        Pageable pageable) {
        Pageable sanitized = PaginationUtils.sanitize(pageable, SORT_FIELDS, Sort.by(Sort.Direction.ASC, "name"));
        Specification<TaskCategory> spec = (root, cq, cb) -> {
            if (cq != null && TaskCategory.class.equals(cq.getResultType())) {
                root.fetch("department", JoinType.LEFT);
            }
            List<Predicate> predicates = new ArrayList<>();
            String pattern = ReferenceDataSupport.likePattern(query);
            if (pattern != null) {
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("name")), pattern, '\\'),
                        cb.like(cb.lower(root.get("code")), pattern, '\\')
                ));
            }
            if (Boolean.TRUE.equals(global)) {
                predicates.add(cb.isNull(root.get("department")));
            } else if (departmentId != null) {
                predicates.add(cb.equal(root.get("department").get("id"), departmentId));
            }
            if (active != null) {
                predicates.add(cb.equal(root.get("active"), active));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
        Page<TaskCategory> page = taskCategoryRepository.findAll(spec, sanitized);
        Map<UUID, Long> taskCounts = new HashMap<>();
        if (page.hasContent()) {
            for (Object[] row : taskCategoryRepository.countTasksByCategory(page.map(TaskCategory::getId).getContent())) {
                taskCounts.put((UUID) row[0], (Long) row[1]);
            }
        }
        return PageResponse.from(page.map(c -> toResponse(c, taskCounts.getOrDefault(c.getId(), 0L))));
    }

    @CacheEvict(value = ReferenceDataService.TASK_CATEGORIES_CACHE, allEntries = true)
    @Transactional
    public AdminTaskCategoryResponse create(CreateTaskCategoryRequest request) {
        String code = request.code().trim();
        String name = request.name().trim();
        if (taskCategoryRepository.existsByCodeIgnoreCase(code)) {
            throw new ConflictException("DUPLICATE_CODE", "A task category with this code already exists.");
        }
        Department department = resolveDepartment(request.departmentId());
        requireUniqueName(name, department, null);
        TaskCategory category = new TaskCategory();
        category.setCode(code);
        category.setName(name);
        category.setDepartment(department);
        category.refreshNameKey();
        category.setActive(true);
        return toResponse(save(category), 0L);
    }

    @CacheEvict(value = ReferenceDataService.TASK_CATEGORIES_CACHE, allEntries = true)
    @Transactional
    public AdminTaskCategoryResponse update(UUID id, UpdateTaskCategoryRequest request) {
        TaskCategory category = taskCategoryRepository.findByIdForUpdate(id).orElseThrow(TaskCategoryAdminService::notFound);
        ReferenceDataSupport.requireVersion(category.getVersion(), request.version());
        UUID currentDepartmentId = category.getDepartment() == null ? null : category.getDepartment().getId();
        Department department = category.getDepartment();
        if (!Objects.equals(currentDepartmentId, request.departmentId())) {
            if (taskCategoryRepository.hasTasks(id) || checklistItemRepository.existsByCategoryId(id)) {
                throw new ConflictException("CATEGORY_SCOPE_LOCKED",
                        "The scope of a category cannot change once tasks or checklists use it.");
            }
            department = resolveDepartment(request.departmentId());
        }
        String name = request.name().trim();
        requireUniqueName(name, department, id);
        category.setName(name);
        category.setDepartment(department);
        category.refreshNameKey();
        return toResponse(save(category));
    }

    @CacheEvict(value = ReferenceDataService.TASK_CATEGORIES_CACHE, allEntries = true)
    @Transactional
    public AdminTaskCategoryResponse setActive(UUID id, boolean active) {
        TaskCategory category = taskCategoryRepository.findByIdForUpdate(id).orElseThrow(TaskCategoryAdminService::notFound);
        if (!active && checklistItemRepository.existsByCategoryIdAndChecklistEnabledTrue(id)) {
            throw ReferenceDataSupport.inUse(
                    "This category is used by an enabled onboarding checklist and cannot be deactivated."
            );
        }
        category.setActive(active);
        return toResponse(taskCategoryRepository.saveAndFlush(category));
    }

    @CacheEvict(value = ReferenceDataService.TASK_CATEGORIES_CACHE, allEntries = true)
    @Transactional
    public void delete(UUID id) {
        TaskCategory category = taskCategoryRepository.findByIdForUpdate(id).orElseThrow(TaskCategoryAdminService::notFound);
        if (taskCategoryRepository.hasTasks(id)
                || checklistItemRepository.existsByCategoryIdAndChecklistEnabledTrue(id)) {
            throw ReferenceDataSupport.inUse(IN_USE);
        }
        checklistItemRepository.clearCategoryOnDisabledChecklists(id);
        try {
            taskCategoryRepository.delete(category);
            taskCategoryRepository.flush();
        } catch (DataIntegrityViolationException e) {
            throw ReferenceDataSupport.inUse(IN_USE);
        }
    }

    private Department resolveDepartment(UUID departmentId) {
        if (departmentId == null) {
            return null;
        }
        return departmentRepository.findById(departmentId)
                .orElseThrow(() -> new BadRequestException("DEPARTMENT_NOT_FOUND", "Selected department does not exist."));
    }

    private void requireUniqueName(String name, Department department, UUID excludeId) {
        List<TaskCategory> sameName = department == null
                ? taskCategoryRepository.findGlobalByName(name)
                : taskCategoryRepository.findByNameInDepartment(name, department.getId());
        if (sameName.stream().anyMatch(c -> !c.getId().equals(excludeId))) {
            throw new ConflictException("DUPLICATE_NAME", "A task category with this name already exists in this scope.");
        }
    }

    private TaskCategory save(TaskCategory category) {
        try {
            return taskCategoryRepository.saveAndFlush(category);
        } catch (DataIntegrityViolationException e) {
            if (ReferenceDataSupport.violates(e, "uk_task_categories_name_key")) {
                throw new ConflictException("DUPLICATE_NAME", "A task category with this name already exists in this scope.");
            }
            throw new ConflictException("DUPLICATE_CODE", "A task category with this code already exists.");
        }
    }

    private AdminTaskCategoryResponse toResponse(TaskCategory c) {
        long tasks = taskCategoryRepository.countTasksByCategory(List.of(c.getId())).stream()
                .findFirst().map(row -> (Long) row[1]).orElse(0L);
        return toResponse(c, tasks);
    }

    private static AdminTaskCategoryResponse toResponse(TaskCategory c, long taskCount) {
        Department d = c.getDepartment();
        return new AdminTaskCategoryResponse(c.getId(), c.getCode(), c.getName(),
                d == null ? null : d.getId(), d == null ? null : d.getName(), d == null || d.isActive(),
                c.isActive(), taskCount, c.getVersion(), c.getUpdatedAt());
    }

    private static NotFoundException notFound() {
        return new NotFoundException("TASK_CATEGORY_NOT_FOUND", "Task category not found.");
    }
}
