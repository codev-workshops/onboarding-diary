package com.onboardingdiary.dto;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record DisableUserRequest(
        @NotNull(message = "Version is required for optimistic locking")
        Long version,

        UUID replacementManagerId
) {
}
