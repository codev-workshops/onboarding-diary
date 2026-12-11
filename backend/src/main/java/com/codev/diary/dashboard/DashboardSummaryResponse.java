package com.codev.diary.dashboard;

import com.codev.diary.security.Role;

public record DashboardSummaryResponse(
        Role role,
        TaskStatusCounts tasksByStatus,
        long overdueTasks,
        long openIssues,
        long feedbackCount,
        long notesCount,
        Long activeRecruits,
        Long activeManagers) {}
