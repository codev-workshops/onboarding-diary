package com.codev.diary.issues;

import java.time.Instant;

public record IssueCommentDto(
        Long id,
        Long issueId,
        Long authorId,
        String authorName,
        String body,
        Instant createdAt,
        Instant updatedAt) {}
