package com.codev.diary.feedback;

import java.time.Instant;

/** Public API representation of a feedback entry. */
public record FeedbackDto(
        Long id,
        Long authorId,
        String authorName,
        Long recipientId,
        String recipientName,
        FeedbackDirection direction,
        Integer rating,
        String body,
        boolean anonymous,
        Instant createdAt) {}
