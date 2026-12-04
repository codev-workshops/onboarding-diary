package com.onboardingdiary.dto;

import com.onboardingdiary.domain.IssueSeverity;
import com.onboardingdiary.domain.IssueStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;

public record CreateIssueRequest(
        @NotNull(message = "Entry date is required.")
        LocalDate entryDate,

        @NotBlank(message = "Issue title is required.")
        @Size(max = 200, message = "Issue title must be at most 200 characters.")
        String title,

        @NotBlank(message = "Issue description is required.")
        @Size(max = 4000, message = "Issue description must be at most 4000 characters.")
        String description,

        @NotNull(message = "Severity is required.")
        IssueSeverity severity,

        IssueStatus initialStatus,

        List<String> tags
) {
    public CreateIssueRequest(
            LocalDate entryDate, String title, String description,
            IssueSeverity severity, IssueStatus initialStatus
    ) {
        this(entryDate, title, description, severity, initialStatus, null);
    }
}
