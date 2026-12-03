package com.onboardingdiary.dto;

import com.onboardingdiary.domain.FeedbackStatus;
import com.onboardingdiary.domain.FeedbackType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record CreateFeedbackRequest(
        @NotNull(message = "Entry date is required.")
        LocalDate entryDate,

        @NotBlank(message = "Feedback subject is required.")
        @Size(max = 150, message = "Feedback subject must be at most 150 characters.")
        String subject,

        @NotNull(message = "Feedback type is required.")
        FeedbackType type,

        @NotBlank(message = "Feedback details are required.")
        @Size(max = 4000, message = "Feedback details must be at most 4000 characters.")
        String details,

        FeedbackStatus initialStatus
) {
}
