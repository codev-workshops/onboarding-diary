package com.onboardingdiary.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class DashboardAnalyticsDtos {

    private DashboardAnalyticsDtos() {
    }

    public enum PeriodGranularity {
        DAY(92),
        WEEK(104),
        MONTH(60);

        private final int maxBuckets;

        PeriodGranularity(int maxBuckets) {
            this.maxBuckets = maxBuckets;
        }

        public int maxBuckets() {
            return maxBuckets;
        }
    }

    public enum TrendRangeMode {
        LAST_12_MONTHS,
        ALL_TIME,
        CUSTOM
    }

    public record TaskVelocityPoint(
            LocalDate periodStart,
            LocalDate periodEnd,
            String label,
            boolean partial,
            long createdCount,
            long completedCount
    ) {
    }

    public record IssueTrendPoint(
            LocalDate periodStart,
            LocalDate periodEnd,
            String label,
            boolean partial,
            long openedCount,
            long resolvedCount
    ) {
    }

    public record DashboardTrendsResponse(
            PeriodGranularity granularity,
            TrendRangeMode range,
            LocalDate dateFrom,
            LocalDate dateTo,
            List<TaskVelocityPoint> taskCompletion,
            List<IssueTrendPoint> issueTrend,
            Double averageDaysToResolve,
            long resolvedIssuesInRange
    ) {
    }

    public record CategoryBreakdownRow(
            UUID categoryId,
            String categoryName,
            String scope,
            boolean other,
            long total,
            long todo,
            long inProgress,
            long blocked,
            long completed,
            int completionPercent
    ) {
    }

    public record DashboardCategoriesResponse(
            long totalTasks,
            int totalCategories,
            List<CategoryBreakdownRow> items
    ) {
    }

    public record OverdueBucket(
            String key,
            String label,
            long count
    ) {
    }

    public record DashboardOverdueBucketsResponse(
            long totalOverdue,
            List<OverdueBucket> buckets
    ) {
    }
}
