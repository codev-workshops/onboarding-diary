package com.codev.diary.dashboard;

import com.codev.diary.security.AuthenticatedUser;
import com.codev.diary.security.CurrentUser;
import com.codev.diary.security.RoleExpressions;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/dashboard")
public class DashboardController {

    private final DashboardService dashboardService;

    public DashboardController(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping("/summary")
    @PreAuthorize(RoleExpressions.ANY_ROLE)
    public DashboardSummaryResponse summary(@CurrentUser AuthenticatedUser caller) {
        return dashboardService.getSummary(caller);
    }

    @GetMapping("/recruits")
    @PreAuthorize(RoleExpressions.MANAGER_OR_ADMIN)
    public DashboardRecruitsResponse recruits(@CurrentUser AuthenticatedUser caller) {
        return dashboardService.getRecruits(caller);
    }
}
