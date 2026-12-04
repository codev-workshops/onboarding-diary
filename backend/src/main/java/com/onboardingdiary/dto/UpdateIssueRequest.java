package com.onboardingdiary.dto;

import com.onboardingdiary.domain.IssueSeverity;
import com.onboardingdiary.domain.IssueStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;

public record UpdateIssueRequest(
        LocalDate entryDate,

        @Size(max = 200, message = "Issue title must be at most 200 characters.")
        String title,

        @Size(max = 4000, message = "Issue description must be at most 4000 characters.")
        String description,

        IssueSeverity severity,

        IssueStatus status,

        @Size(max = 4000, message = "Resolution notes must be at most 4000 characters.")
        String resolutionNotes,

        @NotNull(message = "Record version is required for optimistic locking.")
        Long version,

        List<String> tags
) {
    public UpdateIssueRequest(
            LocalDate entryDate, String title, String description, IssueSeverity severity,
            IssueStatus status, String resolutionNotes, Long version
    ) {
        this(entryDate, title, description, severity, status, resolutionNotes, version, null);
    }
}
