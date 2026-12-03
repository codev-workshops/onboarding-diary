package com.onboardingdiary.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ChallengeCodeRequest(
        @NotBlank(message = "Sign-in session is required") @Size(max = 100) String challengeToken,
        @NotBlank(message = "Authentication code is required") @Size(max = 20) String code
) {
}
