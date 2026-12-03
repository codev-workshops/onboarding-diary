package com.onboardingdiary.dto;

import com.onboardingdiary.domain.UserRole;
import java.time.Instant;
import java.util.UUID;

public record HistoryEntryResponse(
        UUID id,
        UUID actorId,
        String actorName,
        UserRole actorRole,
        Instant occurredAt,
        String field,
        String oldValue,
        String newValue
) {
}
