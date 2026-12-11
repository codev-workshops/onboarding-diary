package com.codev.diary.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(
        @NotBlank @Email @Size(max = 255) String email, @NotBlank @Size(max = PasswordPolicy.MAX_BYTES) String password) {}
