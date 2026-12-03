package com.onboardingdiary.dto;

import com.onboardingdiary.domain.TaskPriority;
import com.onboardingdiary.domain.TaskStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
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
        UUID assigneeId
) {
}
