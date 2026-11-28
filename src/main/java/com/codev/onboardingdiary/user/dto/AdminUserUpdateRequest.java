package com.codev.onboardingdiary.user.dto;

import com.codev.onboardingdiary.user.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record AdminUserUpdateRequest(
        @NotBlank @Size(max = 100) String fullName,
        @NotBlank @Size(min = 3, max = 50) @Pattern(regexp = "^[a-zA-Z0-9._-]+$",
                message = "may contain only letters, digits, '.', '_' and '-'") String username,
        @NotBlank @Email @Size(max = 254) String email,
        @NotNull Role role,
        Long managerId,
        LocalDate startDate,
        @Size(max = 100) String jobTitle,
        @Size(max = 100) String department,
        Integer version) {
}
