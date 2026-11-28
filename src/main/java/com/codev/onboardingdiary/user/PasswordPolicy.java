package com.codev.onboardingdiary.user;

import com.codev.onboardingdiary.common.FieldErrors;

/** Password rules: 8-72 chars, at least one letter and one digit, not equal to the username. */
public final class PasswordPolicy {

    private PasswordPolicy() {
    }

    public static void check(FieldErrors errors, String field, String password, String username) {
        if (password == null) {
            return;
        }
        if (password.length() < 8 || password.length() > 72) {
            errors.add(field, "must be between 8 and 72 characters");
        } else if (!password.matches(".*[A-Za-z].*") || !password.matches(".*\\d.*")) {
            errors.add(field, "must contain at least one letter and one digit");
        } else if (username != null && password.equalsIgnoreCase(username)) {
            errors.add(field, "must not be the same as the username");
        }
    }
}
