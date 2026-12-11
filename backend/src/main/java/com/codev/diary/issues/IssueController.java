package com.codev.diary.issues;

import com.codev.diary.common.PageResponse;
import com.codev.diary.security.AuthenticatedUser;
import com.codev.diary.security.CurrentUser;
import com.codev.diary.security.RoleExpressions;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.SortDefault;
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

/** Issues and issue comments endpoints (G6, G7, G14, G17). */
@RestController
@RequestMapping("/api/v1/issues")
public class IssueController {

    private final IssueService issueService;

    public IssueController(IssueService issueService) {
        this.issueService = issueService;
    }

    @GetMapping
    @PreAuthorize(RoleExpressions.ANY_ROLE)
    public PageResponse<IssueDto> list(
            @CurrentUser AuthenticatedUser caller,
            @RequestParam(required = false) IssueStatus status,
            @RequestParam(required = false) IssuePriority priority,
            @RequestParam(required = false) Long reporterId,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return issueService.list(caller, status, priority, reporterId, pageable);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('RECRUIT')")
    public IssueDto create(
            @CurrentUser AuthenticatedUser caller, @Valid @RequestBody CreateIssueRequest request) {
        return issueService.create(caller, request);
    }

    @GetMapping("/{id}")
    @PreAuthorize(RoleExpressions.ANY_ROLE)
    public IssueDto get(@CurrentUser AuthenticatedUser caller, @PathVariable Long id) {
        return issueService.get(caller, id);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','RECRUIT')")
    public IssueDto update(
            @CurrentUser AuthenticatedUser caller,
            @PathVariable Long id,
            @Valid @RequestBody UpdateIssueRequest request) {
        return issueService.update(caller, id, request);
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize(RoleExpressions.ANY_ROLE)
    public IssueDto updateStatus(
            @CurrentUser AuthenticatedUser caller,
            @PathVariable Long id,
            @Valid @RequestBody UpdateIssueStatusRequest request) {
        return issueService.updateStatus(caller, id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize(RoleExpressions.ADMIN)
    public void delete(@PathVariable Long id) {
        issueService.delete(id);
    }

    @GetMapping("/{id}/comments")
    @PreAuthorize(RoleExpressions.ANY_ROLE)
    public PageResponse<IssueCommentDto> listComments(
            @CurrentUser AuthenticatedUser caller,
            @PathVariable Long id,
            @PageableDefault(size = 20)
                    @SortDefault.SortDefaults({
                        @SortDefault(sort = "createdAt", direction = Sort.Direction.ASC),
                        @SortDefault(sort = "id", direction = Sort.Direction.ASC)
                    })
                    Pageable pageable) {
        return issueService.listComments(caller, id, pageable);
    }

    @PostMapping("/{id}/comments")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(RoleExpressions.ANY_ROLE)
    public IssueCommentDto createComment(
            @CurrentUser AuthenticatedUser caller,
            @PathVariable Long id,
            @Valid @RequestBody CreateIssueCommentRequest request) {
        return issueService.createComment(caller, id, request);
    }

    @PutMapping("/{id}/comments/{commentId}")
    @PreAuthorize(RoleExpressions.ANY_ROLE)
    public IssueCommentDto updateComment(
            @CurrentUser AuthenticatedUser caller,
            @PathVariable Long id,
            @PathVariable Long commentId,
            @Valid @RequestBody UpdateIssueCommentRequest request) {
        return issueService.updateComment(caller, id, commentId, request);
    }

    @DeleteMapping("/{id}/comments/{commentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize(RoleExpressions.ANY_ROLE)
    public void deleteComment(
            @CurrentUser AuthenticatedUser caller, @PathVariable Long id, @PathVariable Long commentId) {
        issueService.deleteComment(caller, id, commentId);
    }
}
