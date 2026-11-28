package com.codev.onboardingdiary.issue;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;

public record IssueRequest(
        @NotBlank @Size(max = 150) String title,
        @Size(max = 4000) String description,
        @NotNull LocalDate issueDate,
        @NotNull IssueCategory category,
        IssueSeverity severity,
        IssueStatus status,
        @Size(max = 2000) String resolution,
        List<String> tags,
        Integer version) {
}
