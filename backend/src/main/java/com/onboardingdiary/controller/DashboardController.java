package com.onboardingdiary.controller;

import com.onboardingdiary.dto.DashboardResponse;
import com.onboardingdiary.dto.TagCountDto;
import com.onboardingdiary.security.AuthenticatedUser;
import com.onboardingdiary.service.DashboardService;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/dashboard")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('RECRUIT', 'MANAGER', 'ADMIN')")
public class DashboardController {

    private final DashboardService dashboardService;

    @GetMapping
    public DashboardResponse getDashboard(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestParam(name = "recruit_id", required = false) UUID recruitId,
            @RequestParam(name = "department_id", required = false) UUID departmentId
    ) {
        return dashboardService.getDashboard(currentUser, recruitId, departmentId);
    }

    @GetMapping("/tags")
    public List<TagCountDto> getTagCloud(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestParam(name = "recruit_id", required = false) UUID recruitId,
            @RequestParam(name = "department_id", required = false) UUID departmentId
    ) {
        return dashboardService.getTagCloud(currentUser, recruitId, departmentId);
    }
}
