package com.onboardingdiary.dto;

import com.onboardingdiary.domain.TaskPriority;
import com.onboardingdiary.domain.TaskStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record TaskResponse(
        UUID id,
        UUID creatorId,
        String creatorName,
        UUID assigneeId,
        String assigneeName,
        String assigneeEmail,
        LocalDate entryDate,
        String title,
        String description,
        UUID categoryId,
        String categoryName,
        TaskPriority priority,
        TaskStatus status,
        UUID departmentId,
        String departmentName,
        UUID managerId,
        String managerName,
        long version,
        Instant createdAt,
        Instant updatedAt,
        /** Whether the task ever had a comment, withdrawn ones included; only filled on single-task responses. */
        Boolean everCommented
) {
}
