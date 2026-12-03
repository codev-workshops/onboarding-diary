package com.onboardingdiary.service;

import com.onboardingdiary.domain.Department;
import com.onboardingdiary.domain.TaskCategory;
import com.onboardingdiary.dto.ReferenceItemResponse;
import com.onboardingdiary.repository.DepartmentRepository;
import com.onboardingdiary.repository.TaskCategoryRepository;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ReferenceDataService {

    public static final String DEPARTMENTS_CACHE = "departments";
    public static final String TASK_CATEGORIES_CACHE = "taskCategories";

    private final DepartmentRepository departmentRepository;
    private final TaskCategoryRepository taskCategoryRepository;

    /** Active departments only, unless {@code includeInactive} (for filters). */
    @Cacheable(value = DEPARTMENTS_CACHE, key = "#includeInactive")
    @Transactional(readOnly = true)
    public List<ReferenceItemResponse> getDepartments(boolean includeInactive) {
        List<Department> departments = includeInactive
                ? departmentRepository.findAll(Sort.by(Sort.Direction.ASC, "name"))
                : departmentRepository.findByActiveTrueOrderByNameAsc();
        return departments.stream()
                .map(d -> new ReferenceItemResponse(d.getId(), d.getCode(), d.getName(), d.isActive(), null))
                .toList();
    }

    /** Every category, for filters. */
    @Cacheable(value = TASK_CATEGORIES_CACHE, key = "'all'")
    @Transactional(readOnly = true)
    public List<ReferenceItemResponse> getAllTaskCategories() {
        return taskCategoryRepository.findAllWithDepartment().stream().map(ReferenceDataService::toItem).toList();
    }

    /** Categories a task of a recruit in {@code departmentId} may use (REQUIREMENTS 11.19.4). */
    @Transactional(readOnly = true)
    public List<ReferenceItemResponse> getSelectableTaskCategories(UUID departmentId) {
        List<TaskCategory> categories = departmentId == null
                ? taskCategoryRepository.findActiveGlobal()
                : taskCategoryRepository.findSelectable(departmentId);
        return categories.stream().map(ReferenceDataService::toItem).toList();
    }

    private static ReferenceItemResponse toItem(TaskCategory c) {
        UUID departmentId = c.getDepartment() == null ? null : c.getDepartment().getId();
        return new ReferenceItemResponse(c.getId(), c.getCode(), c.getName(), c.isActive(), departmentId);
    }
}
