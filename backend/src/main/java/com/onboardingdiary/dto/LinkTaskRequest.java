package com.onboardingdiary.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/** Issue-side link: an existing task ({@code taskId}) or a new Recruit task ({@code newTask}). */
public record LinkTaskRequest(
        UUID taskId,

        @Valid
        CreateTaskRequest newTask,

        @NotNull(message = "Record version is required for optimistic locking.")
        Long version
) {
}
