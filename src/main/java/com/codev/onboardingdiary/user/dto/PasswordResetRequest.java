package com.codev.onboardingdiary.user.dto;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.deser.std.StringDeserializer;
import jakarta.validation.constraints.NotBlank;

public record PasswordResetRequest(@NotBlank @JsonDeserialize(using = StringDeserializer.class) String newPassword) {
}
