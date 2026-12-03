package com.onboardingdiary.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** A task or issue on the other side of a link; {@code status} is the record's enum name. */
public record LinkedRecordResponse(
        UUID id,
        String title,
        String status,
        LocalDate entryDate,
        Instant linkedAt
) {
}
