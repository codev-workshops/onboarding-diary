package com.onboardingdiary.controller;

import com.onboardingdiary.domain.IssueSeverity;
import com.onboardingdiary.domain.IssueStatus;
import com.onboardingdiary.domain.TagMatchMode;
import com.onboardingdiary.dto.CreateIssueRequest;
import com.onboardingdiary.dto.IssueResponse;
import com.onboardingdiary.dto.LinkTaskRequest;
import com.onboardingdiary.dto.LinkedRecordResponse;
import com.onboardingdiary.dto.PageResponse;
import com.onboardingdiary.dto.UpdateIssueRequest;
import com.onboardingdiary.security.AuthenticatedUser;
import com.onboardingdiary.service.IssueService;
import com.onboardingdiary.service.TaskIssueLinkService;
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
@RequestMapping("/api/issues")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('RECRUIT', 'MANAGER', 'ADMIN')")
public class IssueController {

    private final IssueService issueService;
    private final TaskIssueLinkService linkService;

    @GetMapping
    public PageResponse<IssueResponse> listIssues(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestParam(name = "status", required = false) List<IssueStatus> statuses,
            @RequestParam(name = "severity", required = false) List<IssueSeverity> severities,
            @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(name = "recruit_id", required = false) UUID recruitId,
            @RequestParam(name = "department_id", required = false) UUID departmentId,
            @RequestParam(name = "q", required = false) String query,
            @RequestParam(name = "tags", required = false) List<String> tags,
            @RequestParam(name = "tag_match", required = false) TagMatchMode tagMatch,
            @PageableDefault(size = 20) Pageable pageable
    ) {
        return issueService.listIssues(
                currentUser, statuses, severities, from, to, recruitId, departmentId, query, tags, tagMatch, pageable
        );
    }

    @GetMapping(value = "/export.csv", produces = "text/csv; charset=UTF-8")
    public ResponseEntity<byte[]> exportIssuesCsv(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestParam(name = "status", required = false) List<IssueStatus> statuses,
            @RequestParam(name = "severity", required = false) List<IssueSeverity> severities,
            @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(name = "recruit_id", required = false) UUID recruitId,
            @RequestParam(name = "department_id", required = false) UUID departmentId,
            @RequestParam(name = "q", required = false) String query,
            @RequestParam(name = "tags", required = false) List<String> tags,
            @RequestParam(name = "tag_match", required = false) TagMatchMode tagMatch
    ) {
        byte[] csv = issueService.exportIssuesCsv(
                currentUser, statuses, severities, from, to, recruitId, departmentId, query, tags, tagMatch
        );
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType("text/csv; charset=UTF-8"));
        headers.setContentDisposition(ContentDisposition.attachment().filename("onboarding-issues.csv").build());
        return new ResponseEntity<>(csv, headers, HttpStatus.OK);
    }

    @GetMapping("/{id}")
    public IssueResponse getIssue(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable("id") UUID id
    ) {
        return issueService.getIssue(currentUser, id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('RECRUIT')")
    public IssueResponse createIssue(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Valid @RequestBody CreateIssueRequest request
    ) {
        return issueService.createIssue(currentUser, request);
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasRole('RECRUIT')")
    public IssueResponse updateIssue(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable("id") UUID id,
            @Valid @RequestBody UpdateIssueRequest request
    ) {
        return issueService.updateIssue(currentUser, id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('RECRUIT')")
    public void deleteIssue(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable("id") UUID id
    ) {
        issueService.deleteIssue(currentUser, id);
    }

    @GetMapping("/{id}/tasks")
    public List<LinkedRecordResponse> linkedTasks(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable("id") UUID id
    ) {
        return linkService.tasksOfIssue(currentUser, id);
    }

    @PostMapping("/{id}/links")
    @PreAuthorize("hasRole('RECRUIT')")
    public IssueResponse linkTask(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable("id") UUID id,
            @Valid @RequestBody LinkTaskRequest request
    ) {
        linkService.linkFromIssue(currentUser, id, request);
        return issueService.getIssue(currentUser, id);
    }

    @DeleteMapping("/{id}/links/{taskId}")
    @PreAuthorize("hasRole('RECRUIT')")
    public IssueResponse unlinkTask(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable("id") UUID id,
            @PathVariable("taskId") UUID taskId,
            @RequestParam("version") Long version
    ) {
        linkService.unlinkFromIssue(currentUser, id, taskId, version);
        return issueService.getIssue(currentUser, id);
    }
}
