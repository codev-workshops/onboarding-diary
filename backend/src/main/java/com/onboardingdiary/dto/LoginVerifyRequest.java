package com.onboardingdiary.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginVerifyRequest(
        @NotBlank(message = "Sign-in session is required") @Size(max = 100) String challengeToken,
        @Size(max = 20) String code,
        @Size(max = 20) String recoveryCode
) {
}
