package com.onboardingdiary.service;

import com.onboardingdiary.dto.ReferenceItemResponse;
import com.onboardingdiary.repository.DepartmentRepository;
import com.onboardingdiary.repository.TaskCategoryRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ReferenceDataService {

    private final DepartmentRepository departmentRepository;
    private final TaskCategoryRepository taskCategoryRepository;

    @Cacheable("departments")
    @Transactional(readOnly = true)
    public List<ReferenceItemResponse> getDepartments() {
        return departmentRepository.findAll(Sort.by(Sort.Direction.ASC, "name"))
                .stream()
                .map(d -> new ReferenceItemResponse(d.getId(), d.getCode(), d.getName()))
                .toList();
    }

    @Cacheable("taskCategories")
    @Transactional(readOnly = true)
    public List<ReferenceItemResponse> getTaskCategories() {
        return taskCategoryRepository.findAll(Sort.by(Sort.Direction.ASC, "name"))
                .stream()
                .map(c -> new ReferenceItemResponse(c.getId(), c.getCode(), c.getName()))
                .toList();
    }
}
