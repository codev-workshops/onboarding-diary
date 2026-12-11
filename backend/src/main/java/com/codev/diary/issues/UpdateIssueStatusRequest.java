package com.codev.diary.issues;

import jakarta.validation.constraints.NotNull;

public record UpdateIssueStatusRequest(@NotNull IssueStatus status) {}
