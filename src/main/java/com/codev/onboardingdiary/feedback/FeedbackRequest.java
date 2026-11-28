package com.codev.onboardingdiary.feedback;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;

public record FeedbackRequest(
        Long recruitId,
        @NotNull LocalDate feedbackDate,
        FeedbackSource source,
        @Size(max = 100) String givenBy,
        FeedbackSentiment sentiment,
        @NotBlank @Size(max = 4000) String content,
        List<String> tags,
        Integer version) {
}
