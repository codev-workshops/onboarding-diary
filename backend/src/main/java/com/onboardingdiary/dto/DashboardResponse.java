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
        SystemCounters system
) {

    /** Admin-only counters that ignore the Recruit / Department filters; {@code null} for other roles. */
    public record SystemCounters(
            long pendingAccounts,
            long awaitingEmailVerification,
            long unacknowledgedNotifications,
            SmtpWarning smtpWarning
    ) {
    }

    /** Present only while the latest SMTP connectivity check has failed. */
    public record SmtpWarning(Instant lastCheckedAt, String reason) {
    }

    public record TaskSummary(
            long total,
            long completed,
            int completionPercent,
            long drafts,
            long blocked,
            long overdue,
            Map<String, Long> byPriority,
            Map<String, Long> blockedByPriority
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
