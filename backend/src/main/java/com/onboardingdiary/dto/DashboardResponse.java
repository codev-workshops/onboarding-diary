package com.onboardingdiary.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record DashboardResponse(
        TaskSummary tasks,
        IssueSummary issues,
        EntrySummary feedback,
        EntrySummary notes,
        List<RecentEntry> recentEntries,
        Long pendingUsersCount,
        Long unverifiedUsersCount
) {

    public record TaskSummary(
            long total,
            long completed,
            int completionPercent,
            long drafts,
            Map<String, Long> byPriority
    ) {
    }

    public record IssueSummary(
            long total,
            long open,
            long drafts,
            Map<String, Long> openBySeverity
    ) {
    }

    public record EntrySummary(long total, long drafts) {
    }

    public record RecentEntry(
            String entryType,
            UUID id,
            String title,
            String status,
            LocalDate entryDate,
            UUID recruitId,
            String recruitName,
            Instant updatedAt
    ) {
    }
}
