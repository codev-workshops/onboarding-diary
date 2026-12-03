package com.onboardingdiary.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ChallengeRequest(
        @NotBlank(message = "Sign-in session is required") @Size(max = 100) String challengeToken
) {
}
