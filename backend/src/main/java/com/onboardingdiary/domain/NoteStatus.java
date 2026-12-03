package com.onboardingdiary.domain;

public enum NoteStatus {
    PRIVATE,
    SHARED_WITH_MANAGER,
    CLOSED;

    public boolean canTransitionTo(NoteStatus target) {
        if (this == target) {
            return true;
        }
        return switch (this) {
            case PRIVATE -> target == SHARED_WITH_MANAGER;
            case SHARED_WITH_MANAGER -> target == CLOSED;
            case CLOSED -> false;
        };
    }

    public boolean isTerminal() {
        return this == CLOSED;
    }

    public boolean isShared() {
        return this != PRIVATE;
    }
}
