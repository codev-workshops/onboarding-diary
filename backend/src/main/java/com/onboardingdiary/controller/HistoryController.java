package com.onboardingdiary.controller;

import com.onboardingdiary.domain.DiaryEntityType;
import com.onboardingdiary.dto.HistoryEntryResponse;
import com.onboardingdiary.dto.PageResponse;
import com.onboardingdiary.exception.NotFoundException;
import com.onboardingdiary.security.AuthenticatedUser;
import com.onboardingdiary.service.HistoryService;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Change history of Tasks, Issues, Feedback and Notes (US-62). */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('RECRUIT', 'MANAGER', 'ADMIN')")
public class HistoryController {

    private final HistoryService historyService;

    @GetMapping("/{parent:tasks|issues|feedback|notes}/{id}/history")
    public PageResponse<HistoryEntryResponse> history(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable("parent") String parent,
            @PathVariable("id") UUID id,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size
    ) {
        DiaryEntityType type = switch (parent) {
            case "tasks" -> DiaryEntityType.TASK;
            case "issues" -> DiaryEntityType.ISSUE;
            case "feedback" -> DiaryEntityType.FEEDBACK;
            case "notes" -> DiaryEntityType.NOTE;
            default -> throw new NotFoundException("NOT_FOUND", "Resource not found.");
        };
        return historyService.history(currentUser, type, id, page, size);
    }
}
