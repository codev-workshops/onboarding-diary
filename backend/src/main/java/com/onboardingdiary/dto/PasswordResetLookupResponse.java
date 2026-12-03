package com.onboardingdiary.dto;

public record PasswordResetLookupResponse(boolean valid, boolean totpRequired) {
}
