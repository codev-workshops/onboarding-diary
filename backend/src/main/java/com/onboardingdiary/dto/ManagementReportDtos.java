package com.onboardingdiary.dto;

import com.onboardingdiary.dto.ChecklistDtos.ChecklistProgressDto;
import com.onboardingdiary.dto.DashboardAnalyticsDtos.CategoryBreakdownRow;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class ManagementReportDtos {

    private ManagementReportDtos() {}

    public record RecruitProgressSummaryResponse(
            UUID recruitId,
            String recruitName,
            String recruitEmail,
            String departmentName,
            String managerName,
            LocalDate recruitSince,
            LocalDate dateFrom,
            LocalDate dateTo,
            Instant generatedAt,
            long totalTasks,
            long completedTasks,
            double completionPercent,
            long blockedTasks,
            long overdueTasks,
            BigDecimal estimatedHours,
            BigDecimal loggedHours,
            List<CategoryBreakdownRow> tasksByCategory,
            Map<String, Long> tasksByPriority,
            Map<String, Long> issuesBySeverity,
            Map<String, Long> issuesByStatus,
            Map<String, Long> issuesByResolutionTime,
            Double averageDaysToResolve,
            long resolvedIssuesCount,
            Map<String, Long> feedbackByType,
            List<ChecklistProgressDto> checklists
    ) {}

    public record TeamRollupRow(
            UUID recruitId,
            String recruitName,
            String recruitEmail,
            String departmentName,
            String managerName,
            LocalDate recruitSince,
            long tasksPublished,
            long tasksCompleted,
            double completionPercent,
            long tasksBlocked,
            long tasksOverdue,
            BigDecimal estimatedHours,
            BigDecimal loggedHours,
            long openHighCriticalIssues,
            long feedbackPositive,
            long feedbackSuggestion,
            long feedbackConcern,
            LocalDate lastActivityDate
    ) {}

    public record TeamRollupResponse(
            LocalDate dateFrom,
            LocalDate dateTo,
            Instant generatedAt,
            List<TeamRollupRow> rows
    ) {}

    public record OpenRiskRow(
            UUID issueId,
            UUID recruitId,
            String recruitName,
            String managerName,
            String title,
            String severity,
            String status,
            LocalDate publishedDate,
            long daysOpen,
            long blockedTaskCount,
            List<String> blockedTaskTitles
    ) {}

    public record OpenRisksResponse(
            LocalDate dateFrom,
            LocalDate dateTo,
            Instant generatedAt,
            List<OpenRiskRow> rows
    ) {}

    public record FeedbackThemeRow(
            String cohort,
            String departmentName,
            long recruitCount,
            long positiveCount,
            double positivePercent,
            long suggestionCount,
            double suggestionPercent,
            long concernCount,
            double concernPercent,
            long openCount,
            long closedCount,
            long totalFeedback
    ) {}

    public record FeedbackThemesResponse(
            LocalDate dateFrom,
            LocalDate dateTo,
            Instant generatedAt,
            List<FeedbackThemeRow> rows
    ) {}
}
