package com.onboardingdiary.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Manager "Acknowledge & close" on Feedback or a Shared Note (US-61). */
public record AcknowledgeRequest(
        @Size(max = 2000, message = "Comments can be at most 2,000 characters.")
        String comment,
        @NotNull(message = "Record version is required for optimistic locking.")
        Long version
) {}
