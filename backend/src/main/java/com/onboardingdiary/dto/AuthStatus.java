package com.onboardingdiary.dto;

public enum AuthStatus {
    AUTHENTICATED,
    TOTP_REQUIRED,
    PASSWORD_CHANGE_REQUIRED,
    ENROLLMENT_REQUIRED
}
