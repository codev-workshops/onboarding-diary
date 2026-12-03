package com.onboardingdiary.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ChangePasswordRequest(
        @NotBlank(message = "Current password is required")
        String currentPassword,

        @NotBlank(message = "New password is required")
        @Pattern(
                regexp = "^(?=.*[A-Za-z])(?=.*\\d).{8,72}$",
                message = "New password must be 8 to 72 characters and include at least one letter and one number."
        )
        String newPassword,

        @Size(max = 20, message = "Code must be at most 20 characters")
        String code,

        @Size(max = 20, message = "Recovery code must be at most 20 characters")
        String recoveryCode
) {
    public ChangePasswordRequest(String currentPassword, String newPassword) {
        this(currentPassword, newPassword, null, null);
    }
}
