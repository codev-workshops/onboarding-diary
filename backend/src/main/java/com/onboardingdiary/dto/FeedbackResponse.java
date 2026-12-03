package com.onboardingdiary.dto;

import com.onboardingdiary.domain.FeedbackStatus;
import com.onboardingdiary.domain.FeedbackType;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record FeedbackResponse(
        UUID id,
        UUID ownerId,
        String ownerName,
        String ownerEmail,
        LocalDate entryDate,
        String subject,
        FeedbackType type,
        String details,
        FeedbackStatus status,
        UUID departmentId,
        String departmentName,
        UUID managerId,
        String managerName,
        long version,
        Instant createdAt,
        Instant updatedAt
) {
}
