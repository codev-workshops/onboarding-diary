package com.onboardingdiary.dto;

import jakarta.validation.constraints.NotNull;

public record VersionActionRequest(
        @NotNull(message = "Record version is required for optimistic locking.")
        Long version
) {
}
