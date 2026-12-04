package com.onboardingdiary.dto;

import java.math.BigDecimal;
import com.onboardingdiary.domain.TaskPriority;
import com.onboardingdiary.domain.TaskStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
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
        Boolean everCommented,
        LocalDate dueDate,
        BigDecimal estimateHours,
        long timeSpentMinutes,
        /** Past its due date ("today" in the business time zone) and not completed; computed, never stored. */
        boolean overdue,
        List<String> tags,
        ChecklistRefDto checklist
) {
}
