package com.codev.diary.issues;

import java.util.EnumSet;
import java.util.Set;

/** Issue lifecycle states and G6 transitions: OPEN -> IN_PROGRESS -> RESOLVED -> CLOSED, RESOLVED -> OPEN. */
public enum IssueStatus {
    OPEN,
    IN_PROGRESS,
    RESOLVED,
    CLOSED;

    public boolean canTransitionTo(IssueStatus target) {
        if (target == null) {
            return false;
        }
        return allowedNext().contains(target);
    }

    private Set<IssueStatus> allowedNext() {
        return switch (this) {
            case OPEN -> EnumSet.of(IN_PROGRESS);
            case IN_PROGRESS -> EnumSet.of(RESOLVED);
            case RESOLVED -> EnumSet.of(CLOSED, OPEN);
            case CLOSED -> EnumSet.noneOf(IssueStatus.class);
        };
    }
}
