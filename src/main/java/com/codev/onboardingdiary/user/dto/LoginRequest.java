package com.codev.onboardingdiary.user.dto;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.deser.std.StringDeserializer;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(@NotBlank @Size(max = 254) String username,
                           @NotBlank @Size(max = 200) @JsonDeserialize(using = StringDeserializer.class) String password) {
}
