package com.codev.diary.dashboard;

import java.time.LocalDate;

public record RecruitProgressItem(
        long recruitId,
        String fullName,
        String email,
        Long managerId,
        String managerName,
        LocalDate startDate,
        boolean active,
        long tasksDone,
        long tasksTotal,
        double completionPercent,
        long overdueTasks,
        long openIssues) {

    public static double calculateCompletionPercent(long done, long total) {
        if (total <= 0) {
            return 0.0;
        }
        return Math.round((done * 1000.0) / total) / 10.0;
    }
}
