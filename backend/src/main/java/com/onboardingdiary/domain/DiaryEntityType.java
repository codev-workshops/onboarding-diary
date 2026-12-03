package com.onboardingdiary.domain;

/** Parent record kind for polymorphic child rows (comments, audit events). */
public enum DiaryEntityType {
    TASK,
    ISSUE,
    FEEDBACK,
    NOTE
}
