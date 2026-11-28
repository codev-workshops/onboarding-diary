package com.codev.onboardingdiary.user.dto;

import com.codev.onboardingdiary.user.Role;
import com.codev.onboardingdiary.user.User;
import java.time.Instant;
import java.time.LocalDate;

public record UserResponse(Long id, String username, String email, String fullName, Role role, String jobTitle,
                           String department, LocalDate startDate, boolean enabled, ManagerRef manager,
                           Instant createdAt, Instant lastLoginAt, int version) {

    public static UserResponse of(User u) {
        ManagerRef manager = u.getManager() == null ? null
                : new ManagerRef(u.getManager().getId(), u.getManager().getFullName());
        return new UserResponse(u.getId(), u.getUsername(), u.getEmail(), u.getFullName(), u.getRole(),
                u.getJobTitle(), u.getDepartment(), u.getStartDate(), u.isEnabled(), manager, u.getCreatedAt(),
                u.getLastLoginAt(), u.getVersion());
    }
}
