package com.onboardingdiary.dto;

import com.onboardingdiary.domain.FeedbackStatus;
import com.onboardingdiary.domain.FeedbackType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record UpdateFeedbackRequest(
        LocalDate entryDate,

        @Size(max = 150, message = "Feedback subject must be at most 150 characters.")
        String subject,

        FeedbackType type,

        @Size(max = 4000, message = "Feedback details must be at most 4000 characters.")
        String details,

        FeedbackStatus status,

        @NotNull(message = "Record version is required for optimistic locking.")
        Long version
) {
}
