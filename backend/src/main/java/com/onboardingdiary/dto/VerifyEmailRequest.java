package com.onboardingdiary.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record VerifyEmailRequest(
        @NotBlank(message = "Verification link is incomplete") @Size(max = 128) String token,
        @NotBlank(message = "Password is required") @Size(max = 200) String password
) {
}
