package com.onboardingdiary.dto;

import java.time.Instant;
import java.util.UUID;

public record CommentResponse(
        UUID id,
        UUID authorId,
        String authorName,
        String authorRole,
        String body,
        Instant createdAt,
        Instant updatedAt,
        boolean edited,
        Instant editableUntil,
        boolean canModify,
        Long version
) {}
