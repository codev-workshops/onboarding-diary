package com.onboardingdiary.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CodeRequest(
        @NotBlank(message = "Authentication code is required")
        @Size(max = 20, message = "Code must be at most 20 characters")
        String code
) {
}
