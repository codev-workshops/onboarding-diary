package com.onboardingdiary.dto;

import com.onboardingdiary.domain.UserRole;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record AdminUpdateUserRequest(
        @NotNull(message = "Role is required")
        UserRole role,

        UUID departmentId,

        UUID managerId,

        @NotNull(message = "Version is required for optimistic locking")
        Long version
) {
}
