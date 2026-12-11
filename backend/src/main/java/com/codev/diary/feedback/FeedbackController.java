package com.codev.diary.feedback;

import com.codev.diary.common.PageResponse;
import com.codev.diary.security.AuthenticatedUser;
import com.codev.diary.security.CurrentUser;
import com.codev.diary.security.RoleExpressions;
import jakarta.validation.Valid;
import java.time.LocalDate;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Feedback endpoints: list, create, get, and admin moderation delete (G8). */
@RestController
@RequestMapping("/api/v1/feedback")
public class FeedbackController {

    private static final String MANAGER_OR_RECRUIT = "hasAnyRole('MANAGER','RECRUIT')";

    private final FeedbackService feedbackService;

    public FeedbackController(FeedbackService feedbackService) {
        this.feedbackService = feedbackService;
    }

    @GetMapping
    @PreAuthorize(RoleExpressions.ANY_ROLE)
    public PageResponse<FeedbackDto> list(
            @CurrentUser AuthenticatedUser caller,
            @RequestParam(required = false) FeedbackDirection direction,
            @RequestParam(required = false) Long recipientId,
            @RequestParam(required = false) Long authorId,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return feedbackService.list(caller, direction, recipientId, authorId, pageable);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(MANAGER_OR_RECRUIT)
    public FeedbackDto create(
            @CurrentUser AuthenticatedUser caller, @Valid @RequestBody CreateFeedbackRequest request) {
        return feedbackService.create(caller, request);
    }

    @GetMapping("/anonymous-summary")
    @PreAuthorize(RoleExpressions.MANAGER_OR_ADMIN)
    public AnonymousFeedbackSummaryDto anonymousSummary(
            @CurrentUser AuthenticatedUser caller,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return feedbackService.anonymousSummary(caller, from, to);
    }

    @GetMapping("/{id}")
    @PreAuthorize(RoleExpressions.ANY_ROLE)
    public FeedbackDto get(@CurrentUser AuthenticatedUser caller, @PathVariable Long id) {
        return feedbackService.get(caller, id);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize(RoleExpressions.ADMIN)
    public void delete(@PathVariable Long id) {
        feedbackService.delete(id);
    }
}
