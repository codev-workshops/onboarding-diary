package com.codev.diary.tasks;

import java.util.EnumSet;
import java.util.Set;

/** Onboarding task lifecycle states and allowed transitions (G5). */
public enum TaskStatus {
    TODO,
    IN_PROGRESS,
    BLOCKED,
    DONE;

    private static final Set<TaskStatus> FROM_TODO = EnumSet.of(IN_PROGRESS, BLOCKED);
    private static final Set<TaskStatus> FROM_IN_PROGRESS = EnumSet.of(DONE, BLOCKED);
    private static final Set<TaskStatus> FROM_BLOCKED = EnumSet.of(IN_PROGRESS);
    private static final Set<TaskStatus> FROM_DONE = EnumSet.of(IN_PROGRESS);

    public boolean canTransitionTo(TaskStatus next) {
        return switch (this) {
            case TODO -> FROM_TODO.contains(next);
            case IN_PROGRESS -> FROM_IN_PROGRESS.contains(next);
            case BLOCKED -> FROM_BLOCKED.contains(next);
            case DONE -> FROM_DONE.contains(next);
        };
    }
}
