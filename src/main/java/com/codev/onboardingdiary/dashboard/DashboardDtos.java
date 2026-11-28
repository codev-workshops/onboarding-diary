package com.codev.onboardingdiary.dashboard;

import com.codev.onboardingdiary.entry.ActivityItem;
import com.codev.onboardingdiary.task.TaskStatus;
import com.codev.onboardingdiary.user.Role;
import com.codev.onboardingdiary.user.dto.ManagerRef;
import com.codev.onboardingdiary.user.dto.UserResponse;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public final class DashboardDtos {

    private DashboardDtos() {
    }

    public sealed interface Dashboard permits RecruitDashboard, ManagerDashboard, AdminDashboard {
        String type();
    }

    public record RecruitDashboard(String type, Integer onboardingDay, ManagerRef manager, long tasksCompletedThisWeek,
                                   long tasksInProgress, long openIssues, long openHighOrCriticalIssues,
                                   long feedbackLast30Days, List<ActivityItem> recentActivity) implements Dashboard {
    }

    public record AttentionItem(Long recruitId, String fullName, String reason) {
    }

    public record ManagerDashboard(String type, int recruitCount, long openIssues, long openHighOrCriticalIssues,
                                   long teamTasksCompletedThisWeek, List<AttentionItem> needsAttention,
                                   List<ActivityItem> recentActivity) implements Dashboard {
    }

    public record ManagerLoad(Long managerId, String fullName, long recruitCount) {
    }

    public record AdminDashboard(String type, Map<Role, Long> usersByRole, long disabledUsers, long unassignedRecruits,
                                 long entriesLast7Days, List<ManagerLoad> managerLoad) implements Dashboard {
    }

    public record TeamMemberSummary(Long recruitId, String fullName, String jobTitle, LocalDate startDate,
                                    Integer onboardingDay, long tasksCompletedLast7Days, long openIssues,
                                    long openHighOrCriticalIssues, LocalDate lastActivityDate, boolean enabled) {
    }

    public record RecruitOverview(UserResponse profile, Integer onboardingDay, Map<TaskStatus, Long> tasksByStatus,
                                  long openIssues, long openHighOrCriticalIssues, long feedbackCount,
                                  long notesCount, LocalDate lastActivityDate, List<ActivityItem> recentActivity) {
    }
}
