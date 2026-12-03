package com.onboardingdiary.controller;

import com.onboardingdiary.domain.UserRole;
import com.onboardingdiary.dto.ReferenceItemResponse;
import com.onboardingdiary.security.AuthenticatedUser;
import com.onboardingdiary.service.ReferenceDataService;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ReferenceDataController {

    private final ReferenceDataService referenceDataService;

    @GetMapping("/departments")
    public List<ReferenceItemResponse> getDepartments(
            @RequestParam(name = "include_inactive", defaultValue = "false") boolean includeInactive
    ) {
        return referenceDataService.getDepartments(includeInactive);
    }

    @GetMapping("/task-categories")
    public List<ReferenceItemResponse> getTaskCategories(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(name = "include_inactive", defaultValue = "false") boolean includeInactive,
            @RequestParam(name = "department_id", required = false) UUID departmentId
    ) {
        // Managers pick categories for the assignee's department (US-58); Recruits always get their own.
        UUID scope = user.role() == UserRole.RECRUIT || departmentId == null ? user.departmentId() : departmentId;
        return includeInactive
                ? referenceDataService.getAllTaskCategories()
                : referenceDataService.getSelectableTaskCategories(scope);
    }
}
