package com.codev.onboardingdiary.user.dto;

import jakarta.validation.constraints.NotNull;

public record StatusRequest(@NotNull Boolean enabled) {
}
