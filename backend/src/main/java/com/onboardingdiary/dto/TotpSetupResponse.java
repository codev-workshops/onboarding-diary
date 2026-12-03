package com.onboardingdiary.dto;

import java.time.Instant;

public record TotpSetupResponse(String otpauthUri, String manualKey, Instant expiresAt) {
}
