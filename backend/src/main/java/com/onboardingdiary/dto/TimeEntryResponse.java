package com.onboardingdiary.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record TimeEntryResponse(
        UUID id,
        UUID authorId,
        String authorName,
        LocalDate entryDate,
        int minutes,
        String note,
        boolean canModify,
        long version,
        Instant createdAt
) {
}
