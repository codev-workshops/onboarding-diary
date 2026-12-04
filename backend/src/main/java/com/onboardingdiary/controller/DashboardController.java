package com.onboardingdiary.controller;

import com.onboardingdiary.dto.DashboardAnalyticsDtos.DashboardCategoriesResponse;
import com.onboardingdiary.dto.DashboardAnalyticsDtos.DashboardOverdueBucketsResponse;
import com.onboardingdiary.dto.DashboardAnalyticsDtos.DashboardTrendsResponse;
import com.onboardingdiary.dto.DashboardAnalyticsDtos.PeriodGranularity;
import com.onboardingdiary.dto.DashboardAnalyticsDtos.TrendRangeMode;
import com.onboardingdiary.dto.DashboardResponse;
import com.onboardingdiary.dto.TagCountDto;
import com.onboardingdiary.security.AuthenticatedUser;
import com.onboardingdiary.service.DashboardAnalyticsService;
import com.onboardingdiary.service.DashboardService;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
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
    private final DashboardAnalyticsService dashboardAnalyticsService;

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

    @GetMapping("/trends")
    public DashboardTrendsResponse getTrends(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestParam(name = "granularity", required = false) PeriodGranularity granularity,
            @RequestParam(name = "range", required = false) TrendRangeMode range,
            @RequestParam(name = "date_from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFrom,
            @RequestParam(name = "date_to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateTo,
            @RequestParam(name = "recruit_id", required = false) UUID recruitId,
            @RequestParam(name = "department_id", required = false) UUID departmentId
    ) {
        return dashboardAnalyticsService.getTrends(
                currentUser, granularity, range, dateFrom, dateTo, recruitId, departmentId
        );
    }

    @GetMapping("/categories")
    public DashboardCategoriesResponse getCategories(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestParam(name = "recruit_id", required = false) UUID recruitId,
            @RequestParam(name = "department_id", required = false) UUID departmentId,
            @RequestParam(name = "limit", required = false) Integer limit
    ) {
        return dashboardAnalyticsService.getCategories(currentUser, recruitId, departmentId, limit);
    }

    @GetMapping("/overdue-buckets")
    public DashboardOverdueBucketsResponse getOverdueBuckets(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestParam(name = "recruit_id", required = false) UUID recruitId,
            @RequestParam(name = "department_id", required = false) UUID departmentId
    ) {
        return dashboardAnalyticsService.getOverdueBuckets(currentUser, recruitId, departmentId);
    }
}
