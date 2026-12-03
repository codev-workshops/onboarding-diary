package com.onboardingdiary.domain;

public enum FeedbackStatus {
    DRAFT,
    SUBMITTED,
    CLOSED;

    public boolean canTransitionTo(FeedbackStatus target) {
        if (this == target) {
            return true;
        }
        return switch (this) {
            case DRAFT -> target == SUBMITTED;
            case SUBMITTED -> target == CLOSED;
            case CLOSED -> false;
        };
    }

    public boolean isTerminal() {
        return this == CLOSED;
    }

    public boolean isPublished() {
        return this != DRAFT;
    }
}
