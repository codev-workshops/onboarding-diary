package com.codev.onboardingdiary.dashboard;

import com.codev.onboardingdiary.dashboard.DashboardDtos.Dashboard;
import com.codev.onboardingdiary.dashboard.DashboardDtos.RecruitOverview;
import com.codev.onboardingdiary.dashboard.DashboardDtos.TeamMemberSummary;
import com.codev.onboardingdiary.security.CurrentUser;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class DashboardController {

    private final DashboardService service;

    public DashboardController(DashboardService service) {
        this.service = service;
    }

    @GetMapping("/api/dashboard")
    public Dashboard dashboard() {
        return service.forUser(CurrentUser.get());
    }

    @GetMapping("/api/manager/recruits")
    @PreAuthorize("hasRole('MANAGER')")
    public List<TeamMemberSummary> team(@RequestParam(required = false) String sort) {
        return service.team(CurrentUser.get().getId(), sort);
    }

    @GetMapping("/api/manager/recruits/{recruitId}")
    @PreAuthorize("hasRole('MANAGER')")
    public RecruitOverview managerRecruit(@PathVariable Long recruitId) {
        return service.overview(CurrentUser.get(), recruitId);
    }

    @GetMapping("/api/recruits/{recruitId}/overview")
    @PreAuthorize("hasAnyRole('MANAGER', 'ADMIN')")
    public RecruitOverview overview(@PathVariable Long recruitId) {
        return service.overview(CurrentUser.get(), recruitId);
    }
}
