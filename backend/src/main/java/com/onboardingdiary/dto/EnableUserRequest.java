package com.onboardingdiary.dto;

import jakarta.validation.constraints.NotNull;

public record EnableUserRequest(
        @NotNull(message = "Version is required for optimistic locking")
        Long version
) {
}
