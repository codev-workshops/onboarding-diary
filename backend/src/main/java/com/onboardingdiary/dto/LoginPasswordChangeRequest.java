package com.onboardingdiary.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record LoginPasswordChangeRequest(
        @NotBlank(message = "Sign-in session is required") @Size(max = 100) String challengeToken,
        @NotBlank(message = "New password is required")
        @Pattern(
                regexp = "^(?=.*[A-Za-z])(?=.*\\d).{8,72}$",
                message = "New password must be 8 to 72 characters and include at least one letter and one number."
        )
        String newPassword
) {
}
