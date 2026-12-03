package com.onboardingdiary.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateCommentRequest(
        @NotBlank(message = "Comment cannot be empty.")
        @Size(max = 2000, message = "Comments can be at most 2,000 characters.")
        String body
) {}
