package com.onboardingdiary.dto;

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
        Long version
) {
}
