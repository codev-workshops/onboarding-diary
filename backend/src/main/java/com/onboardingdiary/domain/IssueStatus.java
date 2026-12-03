package com.onboardingdiary.domain;

public enum IssueStatus {
    DRAFT,
    OPEN,
    IN_PROGRESS,
    RESOLVED;

    public boolean canTransitionTo(IssueStatus target) {
        if (this == target) {
            return true;
        }
        return switch (this) {
            case DRAFT -> target == OPEN;
            case OPEN -> target == IN_PROGRESS || target == RESOLVED;
            case IN_PROGRESS -> target == RESOLVED;
            case RESOLVED -> false;
        };
    }

    public boolean isTerminal() {
        return this == RESOLVED;
    }

    public boolean isPublished() {
        return this != DRAFT;
    }
}
