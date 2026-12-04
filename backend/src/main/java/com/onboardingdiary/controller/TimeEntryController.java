package com.onboardingdiary.controller;

import com.onboardingdiary.dto.TimeEntryRequest;
import com.onboardingdiary.dto.TimeEntryResponse;
import com.onboardingdiary.security.AuthenticatedUser;
import com.onboardingdiary.service.TimeEntryService;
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

/** Time entries on tasks (US-63); only the assignee logs time. */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('RECRUIT', 'MANAGER', 'ADMIN')")
public class TimeEntryController {

    private final TimeEntryService timeEntryService;

    @GetMapping("/tasks/{id}/time-entries")
    public List<TimeEntryResponse> list(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable("id") UUID taskId
    ) {
        return timeEntryService.list(currentUser, taskId);
    }

    @PostMapping("/tasks/{id}/time-entries")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('RECRUIT')")
    public TimeEntryResponse add(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable("id") UUID taskId,
            @Valid @RequestBody TimeEntryRequest request
    ) {
        return timeEntryService.add(currentUser, taskId, request);
    }

    @PatchMapping("/time-entries/{id}")
    @PreAuthorize("hasRole('RECRUIT')")
    public TimeEntryResponse update(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable("id") UUID id,
            @Valid @RequestBody TimeEntryRequest request
    ) {
        return timeEntryService.update(currentUser, id, request);
    }

    @DeleteMapping("/time-entries/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('RECRUIT')")
    public void delete(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable("id") UUID id,
            @RequestParam(name = "version") Long version
    ) {
        timeEntryService.delete(currentUser, id, version);
    }
}
