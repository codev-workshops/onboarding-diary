package com.onboardingdiary.controller;

import com.onboardingdiary.domain.ChecklistCreationMode;
import com.onboardingdiary.dto.ChecklistDtos.ChecklistDetailResponse;
import com.onboardingdiary.dto.ChecklistDtos.ChecklistProgressDto;
import com.onboardingdiary.dto.ChecklistDtos.ChecklistSummaryResponse;
import com.onboardingdiary.dto.ChecklistDtos.CreateChecklistRequest;
import com.onboardingdiary.dto.ChecklistDtos.DuplicateChecklistRequest;
import com.onboardingdiary.dto.ChecklistDtos.ManualRunRequest;
import com.onboardingdiary.dto.ChecklistDtos.SetChecklistEnabledRequest;
import com.onboardingdiary.dto.ChecklistDtos.UpdateChecklistRequest;
import com.onboardingdiary.dto.RecruitOptionResponse;
import com.onboardingdiary.security.AuthenticatedUser;
import com.onboardingdiary.service.ChecklistGenerationService;
import com.onboardingdiary.service.ChecklistProgressService;
import com.onboardingdiary.service.ChecklistService;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/checklists")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('RECRUIT', 'MANAGER', 'ADMIN')")
public class ChecklistController {

    private final ChecklistService checklistService;
    private final ChecklistGenerationService checklistGenerationService;
    private final ChecklistProgressService checklistProgressService;

    @GetMapping
    public List<ChecklistSummaryResponse> list(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestParam(name = "department_id", required = false) UUID departmentId,
            @RequestParam(name = "mode", required = false) ChecklistCreationMode mode,
            @RequestParam(name = "enabled", required = false) Boolean enabled
    ) {
        return checklistService.list(currentUser, departmentId, mode, enabled);
    }

    @GetMapping("/{id}")
    public ChecklistDetailResponse get(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable UUID id
    ) {
        return checklistService.get(currentUser, id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ChecklistDetailResponse create(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Valid @RequestBody CreateChecklistRequest request
    ) {
        return checklistService.create(currentUser, request);
    }

    @PutMapping("/{id}")
    public ChecklistDetailResponse update(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateChecklistRequest request
    ) {
        return checklistService.update(currentUser, id, request);
    }

    @PatchMapping("/{id}/enabled")
    public ChecklistDetailResponse setEnabled(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable UUID id,
            @Valid @RequestBody SetChecklistEnabledRequest request
    ) {
        return checklistService.setEnabled(currentUser, id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable UUID id
    ) {
        checklistService.delete(currentUser, id);
    }

    @PostMapping("/{id}/duplicate")
    @ResponseStatus(HttpStatus.CREATED)
    public ChecklistDetailResponse duplicate(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable UUID id,
            @Valid @RequestBody DuplicateChecklistRequest request
    ) {
        return checklistService.duplicate(currentUser, id, request);
    }

    @GetMapping("/{id}/eligible-recruits")
    public List<RecruitOptionResponse> listEligibleRecruits(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable UUID id
    ) {
        return checklistGenerationService.listEligibleRecruits(currentUser, id);
    }

    @GetMapping("/{id}/runs")
    public List<ChecklistProgressDto> listRuns(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable UUID id
    ) {
        return checklistProgressService.getRunsForChecklist(currentUser, id);
    }

    @PostMapping("/{id}/runs")
    @ResponseStatus(HttpStatus.CREATED)
    public ChecklistProgressDto runManual(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable UUID id,
            @Valid @RequestBody ManualRunRequest request
    ) {
        return checklistGenerationService.runManualChecklist(currentUser, id, request);
    }
}
