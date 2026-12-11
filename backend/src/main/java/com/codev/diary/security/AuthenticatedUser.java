package com.codev.diary.security;

import com.codev.diary.users.User;
import java.security.Principal;

/** Principal of every authenticated request; resolve it in controllers with {@link CurrentUser}. */
public record AuthenticatedUser(Long id, String email, String fullName, Role role, Long managerId)
        implements Principal {

    public static AuthenticatedUser from(User user) {
        return new AuthenticatedUser(
                user.getId(), user.getEmail(), user.getFullName(), user.getRole(), user.getManagerId());
    }

    @Override
    public String getName() {
        return email;
    }

    public boolean isAdmin() {
        return role == Role.ADMIN;
    }

    public boolean isManager() {
        return role == Role.MANAGER;
    }

    public boolean isRecruit() {
        return role == Role.RECRUIT;
    }
}
