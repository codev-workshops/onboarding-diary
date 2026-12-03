package com.onboardingdiary.controller;

import com.onboardingdiary.dto.AdminTaskCategoryResponse;
import com.onboardingdiary.dto.CreateTaskCategoryRequest;
import com.onboardingdiary.dto.PageResponse;
import com.onboardingdiary.dto.UpdateTaskCategoryRequest;
import com.onboardingdiary.service.TaskCategoryAdminService;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/task-categories")
@RequiredArgsConstructor
public class AdminTaskCategoryController {

    private final TaskCategoryAdminService taskCategoryAdminService;

    @GetMapping
    public PageResponse<AdminTaskCategoryResponse> list(
            @RequestParam(name = "q", required = false) String query,
            @RequestParam(name = "department_id", required = false) UUID departmentId,
            @RequestParam(name = "global", required = false) Boolean global,
            @RequestParam(name = "active", required = false) Boolean active,
            Pageable pageable
    ) {
        return taskCategoryAdminService.list(query, departmentId, global, active, pageable);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AdminTaskCategoryResponse create(@Valid @RequestBody CreateTaskCategoryRequest request) {
        return taskCategoryAdminService.create(request);
    }

    @PatchMapping("/{id}")
    public AdminTaskCategoryResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateTaskCategoryRequest request) {
        return taskCategoryAdminService.update(id, request);
    }

    @PostMapping("/{id}/deactivate")
    public AdminTaskCategoryResponse deactivate(@PathVariable UUID id) {
        return taskCategoryAdminService.setActive(id, false);
    }

    @PostMapping("/{id}/reactivate")
    public AdminTaskCategoryResponse reactivate(@PathVariable UUID id) {
        return taskCategoryAdminService.setActive(id, true);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        taskCategoryAdminService.delete(id);
    }
}
