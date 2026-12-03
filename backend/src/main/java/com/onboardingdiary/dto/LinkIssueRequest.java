package com.onboardingdiary.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/** Task-side link: an existing issue ({@code issueId}) or a new OPEN issue ({@code newIssue}). */
public record LinkIssueRequest(
        UUID issueId,

        @Valid
        CreateIssueRequest newIssue,

        @NotNull(message = "Record version is required for optimistic locking.")
        Long version
) {
}
