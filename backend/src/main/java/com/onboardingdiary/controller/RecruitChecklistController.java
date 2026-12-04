package com.onboardingdiary.controller;

import com.onboardingdiary.dto.ChecklistDtos.ChecklistProgressDto;
import com.onboardingdiary.security.AuthenticatedUser;
import com.onboardingdiary.service.ChecklistProgressService;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/recruits")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('RECRUIT', 'MANAGER', 'ADMIN')")
public class RecruitChecklistController {

    private final ChecklistProgressService checklistProgressService;

    @GetMapping("/{id}/checklist-progress")
    public List<ChecklistProgressDto> getProgress(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable UUID id
    ) {
        return checklistProgressService.getProgressForRecruit(currentUser, id);
    }
}
