package com.codev.diary.feedback;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Payload for creating a feedback entry; direction is derived by the server. */
public record CreateFeedbackRequest(
        @NotNull Long recipientId,
        @NotBlank @Size(max = 4000) String body,
        @Min(1) @Max(5) Integer rating,
        Boolean anonymous) {

    public CreateFeedbackRequest(Long recipientId, String body, Integer rating) {
        this(recipientId, body, rating, null);
    }
}
