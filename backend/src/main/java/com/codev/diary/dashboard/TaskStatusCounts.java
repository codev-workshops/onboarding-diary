package com.codev.diary.dashboard;

public record TaskStatusCounts(long todo, long inProgress, long blocked, long done, long total) {

    public static TaskStatusCounts zero() {
        return new TaskStatusCounts(0, 0, 0, 0, 0);
    }
}
