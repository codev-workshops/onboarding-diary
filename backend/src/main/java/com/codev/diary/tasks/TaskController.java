package com.codev.diary.tasks;

import com.codev.diary.common.PageResponse;
import com.codev.diary.security.AuthenticatedUser;
import com.codev.diary.security.CurrentUser;
import com.codev.diary.security.RoleExpressions;
import jakarta.validation.Valid;
import java.time.LocalDate;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Onboarding task CRUD and status transition endpoints. */
@RestController
@RequestMapping("/api/v1/tasks")
public class TaskController {

    private final TaskService taskService;

    public TaskController(TaskService taskService) {
        this.taskService = taskService;
    }

    @GetMapping
    @PreAuthorize(RoleExpressions.ANY_ROLE)
    public PageResponse<TaskDto> list(
            @CurrentUser AuthenticatedUser caller,
            @RequestParam(required = false) Long recruitId,
            @RequestParam(required = false) TaskStatus status,
            @RequestParam(required = false) TaskCategory category,
            @RequestParam(required = false) LocalDate dueBefore,
            @RequestParam(required = false) Boolean overdue,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return taskService.list(caller, recruitId, status, category, dueBefore, overdue, pageable);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(RoleExpressions.ANY_ROLE)
    public TaskDto create(@CurrentUser AuthenticatedUser caller, @Valid @RequestBody CreateTaskRequest request) {
        return taskService.create(caller, request);
    }

    @GetMapping("/{id}")
    @PreAuthorize(RoleExpressions.ANY_ROLE)
    public TaskDto get(@CurrentUser AuthenticatedUser caller, @PathVariable Long id) {
        return taskService.get(caller, id);
    }

    @PutMapping("/{id}")
    @PreAuthorize(RoleExpressions.ANY_ROLE)
    public TaskDto update(
            @CurrentUser AuthenticatedUser caller,
            @PathVariable Long id,
            @Valid @RequestBody UpdateTaskRequest request) {
        return taskService.update(caller, id, request);
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize(RoleExpressions.ANY_ROLE)
    public TaskDto updateStatus(
            @CurrentUser AuthenticatedUser caller,
            @PathVariable Long id,
            @Valid @RequestBody UpdateTaskStatusRequest request) {
        return taskService.updateStatus(caller, id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize(RoleExpressions.ANY_ROLE)
    public void delete(@CurrentUser AuthenticatedUser caller, @PathVariable Long id) {
        taskService.delete(caller, id);
    }
}
