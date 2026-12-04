package com.onboardingdiary.dto;

import com.onboardingdiary.domain.IssueSeverity;
import com.onboardingdiary.domain.IssueStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record IssueResponse(
        UUID id,
        UUID ownerId,
        String ownerName,
        String ownerEmail,
        LocalDate entryDate,
        String title,
        String description,
        IssueSeverity severity,
        IssueStatus status,
        String resolutionNotes,
        UUID departmentId,
        String departmentName,
        UUID managerId,
        String managerName,
        long version,
        Instant createdAt,
        Instant updatedAt,
        List<String> tags
) {
}
