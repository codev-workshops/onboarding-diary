package com.onboardingdiary.dto;

import com.onboardingdiary.domain.NoteStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record AdditionalNoteResponse(
        UUID id,
        UUID ownerId,
        String ownerName,
        String ownerEmail,
        LocalDate entryDate,
        String title,
        String content,
        List<String> tags,
        NoteStatus status,
        UUID departmentId,
        String departmentName,
        UUID managerId,
        String managerName,
        long version,
        Instant createdAt,
        Instant updatedAt
) {
}
