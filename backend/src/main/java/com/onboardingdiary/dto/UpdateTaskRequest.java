package com.onboardingdiary.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import java.math.BigDecimal;
import com.onboardingdiary.domain.TaskPriority;
import com.onboardingdiary.domain.TaskStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.UUID;

public record UpdateTaskRequest(
        LocalDate entryDate,

        @Size(max = 200, message = "Task title must be at most 200 characters.")
        String title,

        @Size(max = 4000, message = "Task description must be at most 4000 characters.")
        String description,

        UUID categoryId,

        TaskPriority priority,

        TaskStatus status,

        @NotNull(message = "Record version is required for optimistic locking.")
        Long version,

        LocalDate dueDate,

        @DecimalMin(value = "0.25", message = "Estimate must be at least 0.25 hours.")
        @DecimalMax(value = "9999.99", message = "Estimate must be at most 9999.99 hours.")
        BigDecimal estimateHours,

        /** Removes the due date ({@code dueDate} is ignored). */
        Boolean clearDueDate,

        /** Removes the estimate ({@code estimateHours} is ignored). */
        Boolean clearEstimate
) {
}
