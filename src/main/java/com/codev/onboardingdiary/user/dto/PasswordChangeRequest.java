package com.codev.onboardingdiary.user.dto;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.deser.std.StringDeserializer;
import jakarta.validation.constraints.NotBlank;

public record PasswordChangeRequest(
        @NotBlank @JsonDeserialize(using = StringDeserializer.class) String currentPassword,
        @NotBlank @JsonDeserialize(using = StringDeserializer.class) String newPassword,
        @NotBlank @JsonDeserialize(using = StringDeserializer.class) String confirmPassword) {
}
