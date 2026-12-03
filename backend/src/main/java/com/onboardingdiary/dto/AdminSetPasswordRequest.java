package com.onboardingdiary.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Temporary password plus the acting Admin's re-authentication (TOTP/recovery code, or password). */
public record AdminSetPasswordRequest(
        @NotBlank(message = "Password is required")
        @Pattern(
                regexp = "^(?=.*[A-Za-z])(?=.*\\d).{8,72}$",
                message = "Password must be 8 to 72 characters and include at least one letter and one number."
        )
        String newPassword,
        @Size(max = 20) String code,
        @Size(max = 20) String recoveryCode,
        @Size(max = 200) String password
) {
}
