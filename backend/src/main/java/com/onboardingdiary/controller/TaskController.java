package com.onboardingdiary.controller;

import com.onboardingdiary.domain.TagMatchMode;
import com.onboardingdiary.domain.TaskPriority;
import com.onboardingdiary.domain.TaskStatus;
import com.onboardingdiary.dto.ChecklistRefDto;
import com.onboardingdiary.dto.CreateTaskRequest;
import com.onboardingdiary.dto.LinkIssueRequest;
import com.onboardingdiary.dto.LinkedRecordResponse;
import com.onboardingdiary.dto.PageResponse;
import com.onboardingdiary.dto.TaskBoardResponse;
import com.onboardingdiary.dto.TaskResponse;
import com.onboardingdiary.dto.UpdateTaskRequest;
import com.onboardingdiary.security.AuthenticatedUser;
import com.onboardingdiary.service.TaskIssueLinkService;
import com.onboardingdiary.service.TaskService;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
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
@RequestMapping("/api/tasks")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('RECRUIT', 'MANAGER', 'ADMIN')")
public class TaskController {

    private final TaskService taskService;
    private final TaskIssueLinkService linkService;

    @GetMapping
    public PageResponse<TaskResponse> listTasks(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestParam(name = "status", required = false) List<TaskStatus> statuses,
            @RequestParam(name = "priority", required = false) List<TaskPriority> priorities,
            @RequestParam(name = "category_id", required = false) UUID categoryId,
            @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(name = "assignee_id", required = false) UUID assigneeId,
            @RequestParam(name = "department_id", required = false) UUID departmentId,
            @RequestParam(name = "q", required = false) String query,
            @RequestParam(name = "overdue", required = false) Boolean overdue,
            @RequestParam(name = "tags", required = false) List<String> tags,
            @RequestParam(name = "tag_match", required = false) TagMatchMode tagMatch,
            @RequestParam(name = "checklist_id", required = false) UUID checklistId,
            @PageableDefault(size = 20) Pageable pageable
    ) {
        return taskService.listTasks(
                currentUser, statuses, priorities, categoryId, from, to, assigneeId, departmentId, query, overdue, tags, tagMatch, checklistId, pageable
        );
    }

    @GetMapping("/checklists")
    public List<ChecklistRefDto> listTaskChecklists(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        return taskService.listChecklistsInScope(currentUser);
    }

    @GetMapping("/board")
    public TaskBoardResponse board(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestParam(name = "status", required = false) List<TaskStatus> statuses,
            @RequestParam(name = "priority", required = false) List<TaskPriority> priorities,
            @RequestParam(name = "category_id", required = false) UUID categoryId,
            @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(name = "assignee_id", required = false) UUID assigneeId,
            @RequestParam(name = "department_id", required = false) UUID departmentId,
            @RequestParam(name = "q", required = false) String query,
            @RequestParam(name = "overdue", required = false) Boolean overdue,
            @RequestParam(name = "tags", required = false) List<String> tags,
            @RequestParam(name = "tag_match", required = false) TagMatchMode tagMatch,
            @RequestParam(name = "checklist_id", required = false) UUID checklistId,
            @RequestParam(name = "limit", defaultValue = "50") int limit,
            @RequestParam(name = "page", defaultValue = "0") int page
    ) {
        return taskService.board(
                currentUser, statuses, priorities, categoryId, from, to, assigneeId, departmentId, query, overdue, tags, tagMatch, checklistId, limit, page
        );
    }

    @GetMapping(value = "/export.csv", produces = "text/csv; charset=UTF-8")
    public ResponseEntity<byte[]> exportTasksCsv(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestParam(name = "status", required = false) List<TaskStatus> statuses,
            @RequestParam(name = "priority", required = false) List<TaskPriority> priorities,
            @RequestParam(name = "category_id", required = false) UUID categoryId,
            @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(name = "assignee_id", required = false) UUID assigneeId,
            @RequestParam(name = "department_id", required = false) UUID departmentId,
            @RequestParam(name = "q", required = false) String query,
            @RequestParam(name = "overdue", required = false) Boolean overdue,
            @RequestParam(name = "tags", required = false) List<String> tags,
            @RequestParam(name = "tag_match", required = false) TagMatchMode tagMatch,
            @RequestParam(name = "checklist_id", required = false) UUID checklistId
    ) {
        byte[] csv = taskService.exportTasksCsv(
                currentUser, statuses, priorities, categoryId, from, to, assigneeId, departmentId, query, overdue, tags, tagMatch, checklistId
        );
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType("text/csv; charset=UTF-8"));
        headers.setContentDisposition(ContentDisposition.attachment().filename("onboarding-tasks.csv").build());
        return new ResponseEntity<>(csv, headers, HttpStatus.OK);
    }

    @GetMapping("/{id}")
    public TaskResponse getTask(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable("id") UUID id
    ) {
        return taskService.getTask(currentUser, id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('RECRUIT', 'MANAGER')")
    public TaskResponse createTask(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Valid @RequestBody CreateTaskRequest request
    ) {
        return taskService.createTask(currentUser, request);
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasAnyRole('RECRUIT', 'MANAGER')")
    public TaskResponse updateTask(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable("id") UUID id,
            @Valid @RequestBody UpdateTaskRequest request
    ) {
        return taskService.updateTask(currentUser, id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAnyRole('RECRUIT', 'MANAGER')")
    public void deleteTask(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable("id") UUID id
    ) {
        taskService.deleteTask(currentUser, id);
    }

    @GetMapping("/{id}/issues")
    public List<LinkedRecordResponse> linkedIssues(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable("id") UUID id
    ) {
        return linkService.issuesOfTask(currentUser, id);
    }

    @PostMapping("/{id}/links")
    @PreAuthorize("hasRole('RECRUIT')")
    public TaskResponse linkIssue(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable("id") UUID id,
            @Valid @RequestBody LinkIssueRequest request
    ) {
        linkService.linkFromTask(currentUser, id, request);
        return taskService.getTask(currentUser, id);
    }

    @DeleteMapping("/{id}/links/{issueId}")
    @PreAuthorize("hasRole('RECRUIT')")
    public TaskResponse unlinkIssue(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable("id") UUID id,
            @PathVariable("issueId") UUID issueId,
            @RequestParam("version") Long version
    ) {
        linkService.unlinkFromTask(currentUser, id, issueId, version);
        return taskService.getTask(currentUser, id);
    }
}
