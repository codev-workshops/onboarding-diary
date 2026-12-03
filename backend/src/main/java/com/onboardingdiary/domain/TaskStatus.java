package com.onboardingdiary.domain;

public enum TaskStatus {
    DRAFT,
    TODO,
    IN_PROGRESS,
    COMPLETED;

    public boolean canTransitionTo(TaskStatus target) {
        if (this == target) {
            return true;
        }
        return switch (this) {
            case DRAFT -> target == TODO;
            case TODO -> target == IN_PROGRESS;
            case IN_PROGRESS -> target == COMPLETED;
            case COMPLETED -> false;
        };
    }

    public boolean isTerminal() {
        return this == COMPLETED;
    }

    public boolean isPublished() {
        return this != DRAFT;
    }
}
