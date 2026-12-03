package com.onboardingdiary.security;

import com.onboardingdiary.domain.User;
import com.onboardingdiary.domain.UserRole;
import java.util.UUID;

public record AuthenticatedUser(
        UUID id,
        String email,
        String name,
        UserRole role,
        UUID departmentId,
        UUID managerId
) {
    public static AuthenticatedUser from(User user) {
        return new AuthenticatedUser(
                user.getId(),
                user.getEmail(),
                user.getName(),
                user.getRole(),
                user.getDepartment() != null ? user.getDepartment().getId() : null,
                user.getManager() != null ? user.getManager().getId() : null
        );
    }
}
