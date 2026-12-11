package com.codev.diary.notes;

import java.time.Instant;
import java.time.LocalDate;

public record NoteDto(
        Long id,
        Long authorId,
        String authorName,
        LocalDate entryDate,
        String title,
        String body,
        boolean isPrivate,
        Instant createdAt,
        Instant updatedAt) {}
