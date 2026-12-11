package com.codev.diary.users;

import com.codev.diary.security.Role;
import java.time.LocalDate;

/** Public view of a user; never carries the password hash. */
public record UserProfileDto(
        Long id,
        String email,
        String fullName,
        Role role,
        Long managerId,
        String managerName,
        LocalDate startDate,
        boolean active,
        boolean mustChangePassword) {}
