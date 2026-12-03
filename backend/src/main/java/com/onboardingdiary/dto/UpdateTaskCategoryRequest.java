package com.onboardingdiary.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** {@code departmentId == null} makes the category global. */
public record UpdateTaskCategoryRequest(
        @NotBlank @Size(max = 120)
        String name,
        UUID departmentId,
        @NotNull
        Long version
) {
}
