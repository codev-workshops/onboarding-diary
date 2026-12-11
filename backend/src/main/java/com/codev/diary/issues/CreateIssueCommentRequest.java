package com.codev.diary.issues;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateIssueCommentRequest(@NotBlank @Size(max = 2000) String body) {}
