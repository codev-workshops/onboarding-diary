package com.onboardingdiary.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;

/**
 * Sign-in result. {@code AUTHENTICATED} carries a token and user; {@code TOTP_REQUIRED} and
 * {@code ENROLLMENT_REQUIRED} carry only a short-lived challenge token (no JWT before the second factor).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AuthResponse(
        AuthStatus status,
        String token,
        UserProfileResponse user,
        String challengeToken,
        Instant challengeExpiresAt,
        List<String> recoveryCodes,
        Long recoveryCodesRemaining
) {
    public AuthResponse(String token, UserProfileResponse user) {
        this(AuthStatus.AUTHENTICATED, token, user, null, null, null, null);
    }

    public static AuthResponse challenge(AuthStatus status, String challengeToken, Instant expiresAt) {
        return new AuthResponse(status, null, null, challengeToken, expiresAt, null, null);
    }

    public AuthResponse withRecoveryCodes(List<String> codes) {
        return new AuthResponse(status, token, user, challengeToken, challengeExpiresAt, codes, recoveryCodesRemaining);
    }

    public AuthResponse withRecoveryCodesRemaining(long remaining) {
        return new AuthResponse(status, token, user, challengeToken, challengeExpiresAt, recoveryCodes, remaining);
    }
}
