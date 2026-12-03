package com.onboardingdiary.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** {@code departmentId == null} creates a global category. */
public record CreateTaskCategoryRequest(
        @NotBlank @Size(max = 64) @Pattern(regexp = "[A-Z0-9_]+", message = "must contain only uppercase letters, digits and underscores")
        String code,
        @NotBlank @Size(max = 120)
        String name,
        UUID departmentId
) {
}
