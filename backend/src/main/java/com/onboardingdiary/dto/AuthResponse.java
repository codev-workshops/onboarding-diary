package com.onboardingdiary.dto;

public record AuthResponse(
        String token,
        UserProfileResponse user
) {
}
