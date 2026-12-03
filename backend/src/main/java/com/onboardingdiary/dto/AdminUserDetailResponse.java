package com.onboardingdiary.dto;

import java.time.Instant;

/** User Account Detail (Section 11.21); counts and timestamps only, never secrets, hashes or codes. */
public record AdminUserDetailResponse(
        AdminUserResponse user,
        Instant lastLoginAt,
        Instant emailVerifiedAt,
        Instant passwordChangedAt,
        boolean temporaryPasswordPending,
        Instant temporaryPasswordExpiresAt,
        Instant lastSessionRevocationAt,
        TwoFactorStatusResponse twoFactor,
        Integer verificationLinksSentToday
) {
}
