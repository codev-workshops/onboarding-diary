package com.codev.diary.issues;

import java.time.Instant;

public record IssueDto(
        Long id,
        Long reporterId,
        String reporterName,
        Long assigneeId,
        String assigneeName,
        Long taskId,
        String title,
        String description,
        IssuePriority priority,
        IssueStatus status,
        Instant resolvedAt,
        Instant createdAt,
        Instant updatedAt) {}
