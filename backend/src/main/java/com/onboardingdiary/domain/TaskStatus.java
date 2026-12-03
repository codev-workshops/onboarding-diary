package com.onboardingdiary.domain;

public enum TaskStatus {
    DRAFT,
    TODO,
    IN_PROGRESS,
    BLOCKED,
    COMPLETED;

    public boolean canTransitionTo(TaskStatus target) {
        if (this == target) {
            return true;
        }
        return switch (this) {
            case DRAFT -> target == TODO;
            case TODO -> target == IN_PROGRESS || target == BLOCKED;
            case IN_PROGRESS -> target == COMPLETED || target == BLOCKED;
            // Only TaskBlockingService leaves BLOCKED (to IN_PROGRESS, once no linked issue is open).
            case BLOCKED, COMPLETED -> false;
        };
    }

    public boolean isTerminal() {
        return this == COMPLETED;
    }

    public boolean isPublished() {
        return this != DRAFT;
    }
}
