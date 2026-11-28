package com.codev.onboardingdiary.dashboard;

import com.codev.onboardingdiary.common.ApiException;
import com.codev.onboardingdiary.dashboard.DashboardDtos.AdminDashboard;
import com.codev.onboardingdiary.dashboard.DashboardDtos.AttentionItem;
import com.codev.onboardingdiary.dashboard.DashboardDtos.Dashboard;
import com.codev.onboardingdiary.dashboard.DashboardDtos.ManagerDashboard;
import com.codev.onboardingdiary.dashboard.DashboardDtos.ManagerLoad;
import com.codev.onboardingdiary.dashboard.DashboardDtos.RecruitDashboard;
import com.codev.onboardingdiary.dashboard.DashboardDtos.RecruitOverview;
import com.codev.onboardingdiary.dashboard.DashboardDtos.TeamMemberSummary;
import com.codev.onboardingdiary.entry.ActivityService;
import com.codev.onboardingdiary.entry.EntryRules;
import com.codev.onboardingdiary.feedback.FeedbackNoteRepository;
import com.codev.onboardingdiary.issue.IssueRepository;
import com.codev.onboardingdiary.issue.IssueSeverity;
import com.codev.onboardingdiary.issue.IssueStatus;
import com.codev.onboardingdiary.note.GeneralNoteRepository;
import com.codev.onboardingdiary.security.AccessPolicy;
import com.codev.onboardingdiary.security.AppUserDetails;
import com.codev.onboardingdiary.task.TaskRepository;
import com.codev.onboardingdiary.task.TaskStatus;
import com.codev.onboardingdiary.user.AdminUserService;
import com.codev.onboardingdiary.user.Role;
import com.codev.onboardingdiary.user.User;
import com.codev.onboardingdiary.user.UserRepository;
import com.codev.onboardingdiary.user.dto.ManagerRef;
import com.codev.onboardingdiary.user.dto.UserResponse;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.TemporalAdjusters;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class DashboardService {

    private static final Set<IssueSeverity> HIGH_OR_CRITICAL = Set.of(IssueSeverity.HIGH, IssueSeverity.CRITICAL);
    private static final int ATTENTION_WORKING_DAYS = 3;
    private static final Map<String, Comparator<TeamMemberSummary>> TEAM_SORTS = Map.of(
            "fullName", Comparator.comparing(TeamMemberSummary::fullName, String.CASE_INSENSITIVE_ORDER),
            "onboardingDay", Comparator.comparing(TeamMemberSummary::onboardingDay,
                    Comparator.nullsFirst(Comparator.naturalOrder())),
            "tasksCompletedLast7Days", Comparator.comparingLong(TeamMemberSummary::tasksCompletedLast7Days),
            "openIssues", Comparator.comparingLong(TeamMemberSummary::openIssues),
            "openHighOrCriticalIssues", Comparator.comparingLong(TeamMemberSummary::openHighOrCriticalIssues),
            "lastActivityDate", Comparator.comparing(TeamMemberSummary::lastActivityDate,
                    Comparator.nullsFirst(Comparator.naturalOrder())));

    private final UserRepository users;
    private final TaskRepository tasks;
    private final IssueRepository issues;
    private final FeedbackNoteRepository feedback;
    private final GeneralNoteRepository notes;
    private final ActivityService activity;
    private final AccessPolicy access;
    private final AdminUserService adminUsers;
    private final EntryRules rules;

    public DashboardService(UserRepository users, TaskRepository tasks, IssueRepository issues,
                            FeedbackNoteRepository feedback, GeneralNoteRepository notes, ActivityService activity,
                            AccessPolicy access, AdminUserService adminUsers, EntryRules rules) {
        this.users = users;
        this.tasks = tasks;
        this.issues = issues;
        this.feedback = feedback;
        this.notes = notes;
        this.activity = activity;
        this.access = access;
        this.adminUsers = adminUsers;
        this.rules = rules;
    }

    public Dashboard forUser(AppUserDetails caller) {
        return switch (caller.getRole()) {
            case NEW_RECRUIT -> recruitDashboard(caller.getId());
            case MANAGER -> managerDashboard(caller.getId());
            case ADMIN -> adminDashboard();
        };
    }

    private RecruitDashboard recruitDashboard(Long recruitId) {
        User recruit = users.findById(recruitId).orElseThrow(() -> ApiException.notFound("User not found"));
        LocalDate today = rules.today();
        List<Long> ids = List.of(recruitId);
        ManagerRef manager = recruit.getManager() == null ? null
                : new ManagerRef(recruit.getManager().getId(), recruit.getManager().getFullName());
        return new RecruitDashboard("RECRUIT", ActivityService.onboardingDay(recruit, today), manager,
                tasks.countByRecruitIdInAndStatusAndTaskDateBetween(ids, TaskStatus.COMPLETED, weekStart(today),
                        weekStart(today).plusDays(6)),
                tasks.countByRecruitIdAndStatus(recruitId, TaskStatus.IN_PROGRESS),
                issues.countByRecruitIdInAndStatusNot(ids, IssueStatus.RESOLVED),
                issues.countByRecruitIdInAndStatusNotAndSeverityIn(ids, IssueStatus.RESOLVED, HIGH_OR_CRITICAL),
                feedback.countByRecruitIdAndFeedbackDateGreaterThanEqual(recruitId, today.minusDays(29)),
                activity.recent(ids, Map.of(recruitId, recruit.getFullName()), today, 10));
    }

    private ManagerDashboard managerDashboard(Long managerId) {
        List<User> team = users.findByManager_IdOrderByFullNameAsc(managerId);
        LocalDate today = rules.today();
        List<Long> ids = team.stream().map(User::getId).toList();
        Map<Long, String> names = team.stream().collect(Collectors.toMap(User::getId, User::getFullName));
        Map<Long, Map<IssueSeverity, Long>> open = openIssuesBySeverity(ids);
        Map<Long, LocalDate> lastActivity = activity.lastActivities(ids, today);
        List<AttentionItem> attention = team.stream()
                .map(r -> attentionReason(r, today, open.getOrDefault(r.getId(), Map.of()),
                        lastActivity.get(r.getId())))
                .filter(a -> a.reason() != null)
                .toList();
        return new ManagerDashboard("MANAGER", team.size(),
                ids.isEmpty() ? 0 : issues.countByRecruitIdInAndStatusNot(ids, IssueStatus.RESOLVED),
                ids.isEmpty() ? 0 : issues.countByRecruitIdInAndStatusNotAndSeverityIn(ids, IssueStatus.RESOLVED,
                        HIGH_OR_CRITICAL),
                ids.isEmpty() ? 0 : tasks.countByRecruitIdInAndStatusAndTaskDateBetween(ids, TaskStatus.COMPLETED,
                        weekStart(today), weekStart(today).plusDays(6)),
                attention, activity.recent(ids, names, today, 15));
    }

    /** recruitId -> severity -> number of unresolved issues, in one grouped query. */
    private Map<Long, Map<IssueSeverity, Long>> openIssuesBySeverity(List<Long> ids) {
        Map<Long, Map<IssueSeverity, Long>> result = new java.util.HashMap<>();
        if (ids.isEmpty()) {
            return result;
        }
        for (Object[] row : issues.countBySeverityPerRecruit(ids, IssueStatus.RESOLVED)) {
            result.computeIfAbsent((Long) row[0], k -> new EnumMap<>(IssueSeverity.class))
                    .put((IssueSeverity) row[1], (Long) row[2]);
        }
        return result;
    }

    private AttentionItem attentionReason(User recruit, LocalDate today, Map<IssueSeverity, Long> open,
                                          LocalDate last) {
        long critical = open.getOrDefault(IssueSeverity.CRITICAL, 0L);
        long high = open.getOrDefault(IssueSeverity.HIGH, 0L);
        String reason = null;
        if (critical > 0) {
            reason = critical + " CRITICAL issue" + (critical > 1 ? "s" : "") + " open";
        } else if (high > 0) {
            reason = high + " HIGH issue" + (high > 1 ? "s" : "") + " open";
        } else {
            if (last != null) {
                int idle = ActivityService.workingDaysSince(last, today);
                if (idle >= ATTENTION_WORKING_DAYS) {
                    reason = "No activity for " + idle + " working days";
                }
            } else {
                LocalDate since = recruit.getStartDate() != null ? recruit.getStartDate()
                        : LocalDate.ofInstant(recruit.getCreatedAt(), ZoneOffset.UTC);
                if (!since.isAfter(today) && ActivityService.workingDaysSince(since, today) >= ATTENTION_WORKING_DAYS) {
                    reason = "No activity yet";
                }
            }
        }
        return new AttentionItem(recruit.getId(), recruit.getFullName(), reason);
    }

    private AdminDashboard adminDashboard() {
        Map<Role, Long> byRole = new EnumMap<>(Role.class);
        for (Role role : Role.values()) {
            byRole.put(role, users.countByRole(role));
        }
        Instant since = Instant.now().minus(Duration.ofDays(7));
        long entries = tasks.countByCreatedAtAfter(since) + issues.countByCreatedAtAfter(since)
                + feedback.countByCreatedAtAfter(since) + notes.countByCreatedAtAfter(since);
        Map<Long, Long> counts = adminUsers.recruitCounts();
        List<ManagerLoad> load = users.findByRoleAndEnabledTrueOrderByFullNameAsc(Role.MANAGER).stream()
                .map(m -> new ManagerLoad(m.getId(), m.getFullName(), counts.getOrDefault(m.getId(), 0L)))
                .toList();
        return new AdminDashboard("ADMIN", byRole, users.countByEnabledFalse(),
                users.countByRoleAndManagerIsNull(Role.NEW_RECRUIT), entries, load);
    }

    public List<TeamMemberSummary> team(Long managerId, String sort) {
        LocalDate today = rules.today();
        List<User> team = users.findByManager_IdOrderByFullNameAsc(managerId);
        List<Long> ids = team.stream().map(User::getId).toList();
        Map<Long, Map<IssueSeverity, Long>> open = openIssuesBySeverity(ids);
        Map<Long, LocalDate> lastActivity = activity.lastActivities(ids, today);
        Map<Long, Long> completed = new java.util.HashMap<>();
        if (!ids.isEmpty()) {
            tasks.countPerRecruit(ids, TaskStatus.COMPLETED, today.minusDays(6), today)
                    .forEach(row -> completed.put((Long) row[0], (Long) row[1]));
        }
        List<TeamMemberSummary> rows = team.stream()
                .map(r -> summary(r, today, open.getOrDefault(r.getId(), Map.of()),
                        completed.getOrDefault(r.getId(), 0L), lastActivity.get(r.getId())))
                .toList();
        return rows.stream().sorted(teamComparator(sort)).toList();
    }

    private Comparator<TeamMemberSummary> teamComparator(String sort) {
        Comparator<TeamMemberSummary> byName = TEAM_SORTS.get("fullName");
        if (sort == null || sort.isBlank()) {
            return TEAM_SORTS.get("openHighOrCriticalIssues").reversed().thenComparing(byName);
        }
        String[] parts = sort.split(",");
        Comparator<TeamMemberSummary> base = TEAM_SORTS.get(parts[0].trim());
        if (base == null || parts.length > 2) {
            throw ApiException.invalidField("sort", "must be one of " + TEAM_SORTS.keySet()
                    + " optionally followed by ,asc or ,desc");
        }
        boolean desc = parts.length == 2 && parts[1].trim().equalsIgnoreCase("desc");
        if (parts.length == 2 && !desc && !parts[1].trim().equalsIgnoreCase("asc")) {
            throw ApiException.invalidField("sort", "direction must be asc or desc");
        }
        return (desc ? base.reversed() : base).thenComparing(byName);
    }

    private TeamMemberSummary summary(User r, LocalDate today, Map<IssueSeverity, Long> open, long completed,
                                      LocalDate lastActivity) {
        long openTotal = open.values().stream().mapToLong(Long::longValue).sum();
        long highOrCritical = HIGH_OR_CRITICAL.stream().mapToLong(s -> open.getOrDefault(s, 0L)).sum();
        return new TeamMemberSummary(r.getId(), r.getFullName(), r.getJobTitle(), r.getStartDate(),
                ActivityService.onboardingDay(r, today), completed, openTotal, highOrCritical, lastActivity,
                r.isEnabled());
    }

    public RecruitOverview overview(AppUserDetails caller, Long recruitId) {
        User recruit = access.requireReadableRecruit(caller, recruitId);
        LocalDate today = rules.today();
        List<Long> ids = List.of(recruitId);
        Map<TaskStatus, Long> byStatus = new EnumMap<>(TaskStatus.class);
        for (TaskStatus s : TaskStatus.values()) {
            byStatus.put(s, tasks.countByRecruitIdAndStatus(recruitId, s));
        }
        return new RecruitOverview(UserResponse.of(recruit), ActivityService.onboardingDay(recruit, today), byStatus,
                issues.countByRecruitIdInAndStatusNot(ids, IssueStatus.RESOLVED),
                issues.countByRecruitIdInAndStatusNotAndSeverityIn(ids, IssueStatus.RESOLVED, HIGH_OR_CRITICAL),
                feedback.countByRecruitId(recruitId), notes.countByRecruitId(recruitId),
                activity.lastActivity(recruitId, today),
                activity.recent(ids, Map.of(recruitId, recruit.getFullName()), today, 10));
    }

    private static LocalDate weekStart(LocalDate today) {
        return today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }
}
