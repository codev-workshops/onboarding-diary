package com.onboardingdiary.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import java.math.BigDecimal;
import com.onboardingdiary.domain.TaskPriority;
import com.onboardingdiary.domain.TaskStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record CreateTaskRequest(
        @NotNull(message = "Entry date is required.")
        LocalDate entryDate,

        @NotBlank(message = "Task title is required.")
        @Size(max = 200, message = "Task title must be at most 200 characters.")
        String title,

        @NotBlank(message = "Task description is required.")
        @Size(max = 4000, message = "Task description must be at most 4000 characters.")
        String description,

        @NotNull(message = "Task category is required.")
        UUID categoryId,

        @NotNull(message = "Priority is required.")
        TaskPriority priority,

        TaskStatus initialStatus,

        /** Manager-assigned task (US-58): the Manager's recruit. Recruits omit it. */
        UUID assigneeId,

        LocalDate dueDate,

        @DecimalMin(value = "0.25", message = "Estimate must be at least 0.25 hours.")
        @DecimalMax(value = "9999.99", message = "Estimate must be at most 9999.99 hours.")
        BigDecimal estimateHours,

        List<String> tags
) {
    public CreateTaskRequest(
            LocalDate entryDate, String title, String description, UUID categoryId,
            TaskPriority priority, TaskStatus initialStatus, UUID assigneeId,
            LocalDate dueDate, BigDecimal estimateHours
    ) {
        this(entryDate, title, description, categoryId, priority, initialStatus, assigneeId, dueDate, estimateHours, null);
    }
}
