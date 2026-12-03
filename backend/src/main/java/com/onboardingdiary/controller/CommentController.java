package com.onboardingdiary.controller;

import com.onboardingdiary.domain.DiaryEntityType;
import com.onboardingdiary.dto.CommentResponse;
import com.onboardingdiary.dto.CreateCommentRequest;
import com.onboardingdiary.dto.UpdateCommentRequest;
import com.onboardingdiary.exception.NotFoundException;
import com.onboardingdiary.security.AuthenticatedUser;
import com.onboardingdiary.service.CommentService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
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

/** Comments on Tasks, Issues, Feedback and Shared Notes (US-60). */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('RECRUIT', 'MANAGER', 'ADMIN')")
public class CommentController {

    private final CommentService commentService;

    @GetMapping("/{parent:tasks|issues|feedback|notes}/{id}/comments")
    public List<CommentResponse> list(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable("parent") String parent,
            @PathVariable("id") UUID id
    ) {
        return commentService.list(currentUser, type(parent), id);
    }

    @PostMapping("/{parent:tasks|issues|feedback|notes}/{id}/comments")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('RECRUIT', 'MANAGER')")
    public CommentResponse add(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable("parent") String parent,
            @PathVariable("id") UUID id,
            @Valid @RequestBody CreateCommentRequest request
    ) {
        return commentService.add(currentUser, type(parent), id, request);
    }

    @PatchMapping("/comments/{id}")
    @PreAuthorize("hasAnyRole('RECRUIT', 'MANAGER')")
    public CommentResponse update(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable("id") UUID id,
            @Valid @RequestBody UpdateCommentRequest request
    ) {
        return commentService.update(currentUser, id, request);
    }

    @DeleteMapping("/comments/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAnyRole('RECRUIT', 'MANAGER')")
    public void delete(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable("id") UUID id,
            @RequestParam(name = "version") Long version
    ) {
        commentService.delete(currentUser, id, version);
    }

    private static DiaryEntityType type(String parent) {
        return switch (parent) {
            case "tasks" -> DiaryEntityType.TASK;
            case "issues" -> DiaryEntityType.ISSUE;
            case "feedback" -> DiaryEntityType.FEEDBACK;
            case "notes" -> DiaryEntityType.NOTE;
            default -> throw new NotFoundException("NOT_FOUND", "Resource not found.");
        };
    }
}
