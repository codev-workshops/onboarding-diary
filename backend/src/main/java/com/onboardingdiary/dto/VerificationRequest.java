package com.onboardingdiary.dto;

import jakarta.validation.constraints.Size;

/** A TOTP code or a recovery code (Section 11.3.4). */
public record VerificationRequest(
        @Size(max = 20, message = "Code must be at most 20 characters") String code,
        @Size(max = 20, message = "Recovery code must be at most 20 characters") String recoveryCode
) {
    public static VerificationRequest empty() {
        return new VerificationRequest(null, null);
    }
}
