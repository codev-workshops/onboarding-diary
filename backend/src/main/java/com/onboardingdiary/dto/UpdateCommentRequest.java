package com.onboardingdiary.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateCommentRequest(
        @NotBlank(message = "Comment cannot be empty.")
        @Size(max = 2000, message = "Comments can be at most 2,000 characters.")
        String body,
        @NotNull(message = "Record version is required for optimistic locking.")
        Long version
) {}
