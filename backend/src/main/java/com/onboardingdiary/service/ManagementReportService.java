package com.onboardingdiary.service;

import com.onboardingdiary.config.BusinessTime;
import com.onboardingdiary.domain.AdditionalNote;
import com.onboardingdiary.domain.Feedback;
import com.onboardingdiary.domain.FeedbackStatus;
import com.onboardingdiary.domain.FeedbackType;
import com.onboardingdiary.domain.Issue;
import com.onboardingdiary.domain.IssueSeverity;
import com.onboardingdiary.domain.IssueStatus;
import com.onboardingdiary.domain.NoteStatus;
import com.onboardingdiary.domain.Task;
import com.onboardingdiary.domain.TaskIssueLink;
import com.onboardingdiary.domain.TaskStatus;
import com.onboardingdiary.domain.TimeEntry;
import com.onboardingdiary.domain.User;
import com.onboardingdiary.domain.UserRole;
import com.onboardingdiary.dto.ManagementReportDtos.FeedbackThemeRow;
import com.onboardingdiary.dto.ManagementReportDtos.FeedbackThemesResponse;
import com.onboardingdiary.dto.ManagementReportDtos.OpenRiskRow;
import com.onboardingdiary.dto.ManagementReportDtos.OpenRisksResponse;
import com.onboardingdiary.dto.ManagementReportDtos.TeamRollupRow;
import com.onboardingdiary.dto.ManagementReportDtos.TeamRollupResponse;
import com.onboardingdiary.exception.BadRequestException;
import com.onboardingdiary.exception.ForbiddenException;
import com.onboardingdiary.security.AuthenticatedUser;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Tuple;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Management reports (US-80 Team Rollup, US-81 Open Risks, US-82 Feedback Themes).
 * Uses grouped queries merged in memory (no N+1) and enforces role scope and Privacy Invariant.
 */
@Service
@RequiredArgsConstructor
public class ManagementReportService {

    private static final DateTimeFormatter COHORT_FMT = DateTimeFormatter.ofPattern("yyyy-MM");

    private final EntityManager entityManager;
    private final RecruitLookupService recruitLookupService;
    private final BusinessTime businessTime;

    @Transactional(readOnly = true)
    public TeamRollupResponse getTeamRollup(
            AuthenticatedUser currentUser,
            UUID recruitId,
            UUID managerId,
            UUID departmentId,
            LocalDate from,
            LocalDate to
    ) {
        requireManagerOrAdmin(currentUser);
        validateDateRange(from, to);
        List<User> recruits = loadScopedRecruits(currentUser, recruitId, managerId, departmentId);
        Instant now = businessTime.now();
        if (recruits.isEmpty()) {
            return new TeamRollupResponse(from, to, now, List.of());
        }

        UUID managerScopeId = currentUser.role() == UserRole.MANAGER ? currentUser.id() : null;
        List<UUID> recruitIds = recruits.stream().map(User::getId).toList();
        LocalDate today = businessTime.today();
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();

        Map<UUID, RollupAcc> accs = new HashMap<>();
        for (UUID id : recruitIds) {
            accs.put(id, new RollupAcc());
        }

        // 1. Tasks in date range (published, completed, estimated hours)
        CriteriaQuery<Tuple> taskQ = cb.createTupleQuery();
        Root<Task> taskRoot = taskQ.from(Task.class);
        List<Predicate> taskPreds = new ArrayList<>();
        taskPreds.add(taskRoot.get("assignee").get("id").in(recruitIds));
        taskPreds.add(cb.notEqual(taskRoot.get("status"), TaskStatus.DRAFT));
        if (managerScopeId != null) {
            taskPreds.add(cb.equal(taskRoot.get("manager").get("id"), managerScopeId));
        }
        addDatePredicates(cb, taskRoot, from, to, taskPreds);
        taskQ.multiselect(
                taskRoot.get("assignee").get("id"),
                taskRoot.get("status"),
                cb.count(taskRoot),
                cb.sum(cb.coalesce(taskRoot.get("estimateHours"), BigDecimal.ZERO))
        ).where(taskPreds.toArray(Predicate[]::new))
                .groupBy(taskRoot.get("assignee").get("id"), taskRoot.get("status"));
        for (Tuple row : entityManager.createQuery(taskQ).getResultList()) {
            RollupAcc acc = accs.get(row.get(0, UUID.class));
            TaskStatus status = row.get(1, TaskStatus.class);
            long cnt = ((Number) row.get(2)).longValue();
            BigDecimal est = ProgressAggregator.toBigDecimal(row.get(3));
            acc.tasksPublished += cnt;
            if (status == TaskStatus.COMPLETED) acc.tasksCompleted += cnt;
            acc.estimatedHours = acc.estimatedHours.add(est);
        }

        // 2. Current-state Blocked tasks
        CriteriaQuery<Tuple> blockedQ = cb.createTupleQuery();
        Root<Task> blockedRoot = blockedQ.from(Task.class);
        List<Predicate> blockedPreds = new ArrayList<>();
        blockedPreds.add(blockedRoot.get("assignee").get("id").in(recruitIds));
        blockedPreds.add(cb.equal(blockedRoot.get("status"), TaskStatus.BLOCKED));
        if (managerScopeId != null) {
            blockedPreds.add(cb.equal(blockedRoot.get("manager").get("id"), managerScopeId));
        }
        blockedQ.multiselect(blockedRoot.get("assignee").get("id"), cb.count(blockedRoot))
                .where(blockedPreds.toArray(Predicate[]::new))
                .groupBy(blockedRoot.get("assignee").get("id"));
        for (Tuple row : entityManager.createQuery(blockedQ).getResultList()) {
            accs.get(row.get(0, UUID.class)).tasksBlocked = ((Number) row.get(1)).longValue();
        }

        // 3. Current-state Overdue tasks
        CriteriaQuery<Tuple> overdueQ = cb.createTupleQuery();
        Root<Task> overdueRoot = overdueQ.from(Task.class);
        List<Predicate> overduePreds = new ArrayList<>();
        overduePreds.add(overdueRoot.get("assignee").get("id").in(recruitIds));
        overduePreds.add(cb.notEqual(overdueRoot.get("status"), TaskStatus.DRAFT));
        overduePreds.add(cb.notEqual(overdueRoot.get("status"), TaskStatus.COMPLETED));
        overduePreds.add(cb.isNotNull(overdueRoot.get("dueDate")));
        overduePreds.add(cb.lessThan(overdueRoot.get("dueDate"), today));
        if (managerScopeId != null) {
            overduePreds.add(cb.equal(overdueRoot.get("manager").get("id"), managerScopeId));
        }
        overdueQ.multiselect(overdueRoot.get("assignee").get("id"), cb.count(overdueRoot))
                .where(overduePreds.toArray(Predicate[]::new))
                .groupBy(overdueRoot.get("assignee").get("id"));
        for (Tuple row : entityManager.createQuery(overdueQ).getResultList()) {
            accs.get(row.get(0, UUID.class)).tasksOverdue = ((Number) row.get(1)).longValue();
        }

        // 4. Logged hours (time entries on published tasks in date range)
        CriteriaQuery<Tuple> timeQ = cb.createTupleQuery();
        Root<TimeEntry> teRoot = timeQ.from(TimeEntry.class);
        Join<TimeEntry, Task> teTask = teRoot.join("task");
        List<Predicate> tePreds = new ArrayList<>();
        tePreds.add(teTask.get("assignee").get("id").in(recruitIds));
        tePreds.add(cb.notEqual(teTask.get("status"), TaskStatus.DRAFT));
        if (managerScopeId != null) {
            tePreds.add(cb.equal(teTask.get("manager").get("id"), managerScopeId));
        }
        if (from != null) tePreds.add(cb.greaterThanOrEqualTo(teRoot.get("entryDate"), from));
        if (to != null) tePreds.add(cb.lessThanOrEqualTo(teRoot.get("entryDate"), to));
        timeQ.multiselect(teTask.get("assignee").get("id"), cb.coalesce(cb.sumAsLong(teRoot.get("minutes")), 0L))
                .where(tePreds.toArray(Predicate[]::new))
                .groupBy(teTask.get("assignee").get("id"));
        for (Tuple row : entityManager.createQuery(timeQ).getResultList()) {
            accs.get(row.get(0, UUID.class)).loggedMinutes = ((Number) row.get(1)).longValue();
        }

        // 5. Current-state Open High/Critical issues
        CriteriaQuery<Tuple> issueQ = cb.createTupleQuery();
        Root<Issue> issueRoot = issueQ.from(Issue.class);
        List<Predicate> issuePreds = new ArrayList<>();
        issuePreds.add(issueRoot.get("owner").get("id").in(recruitIds));
        issuePreds.add(issueRoot.get("status").in(IssueStatus.OPEN, IssueStatus.IN_PROGRESS));
        issuePreds.add(issueRoot.get("severity").in(IssueSeverity.HIGH, IssueSeverity.CRITICAL));
        if (managerScopeId != null) {
            issuePreds.add(cb.equal(issueRoot.get("manager").get("id"), managerScopeId));
        }
        issueQ.multiselect(issueRoot.get("owner").get("id"), cb.count(issueRoot))
                .where(issuePreds.toArray(Predicate[]::new))
                .groupBy(issueRoot.get("owner").get("id"));
        for (Tuple row : entityManager.createQuery(issueQ).getResultList()) {
            accs.get(row.get(0, UUID.class)).openHighCriticalIssues = ((Number) row.get(1)).longValue();
        }

        // 6. Feedback counts by type in date range
        CriteriaQuery<Tuple> fbQ = cb.createTupleQuery();
        Root<Feedback> fbRoot = fbQ.from(Feedback.class);
        List<Predicate> fbPreds = new ArrayList<>();
        fbPreds.add(fbRoot.get("owner").get("id").in(recruitIds));
        fbPreds.add(cb.notEqual(fbRoot.get("status"), FeedbackStatus.DRAFT));
        if (managerScopeId != null) {
            fbPreds.add(cb.equal(fbRoot.get("manager").get("id"), managerScopeId));
        }
        addDatePredicates(cb, fbRoot, from, to, fbPreds);
        fbQ.multiselect(fbRoot.get("owner").get("id"), fbRoot.get("type"), cb.count(fbRoot))
                .where(fbPreds.toArray(Predicate[]::new))
                .groupBy(fbRoot.get("owner").get("id"), fbRoot.get("type"));
        for (Tuple row : entityManager.createQuery(fbQ).getResultList()) {
            RollupAcc acc = accs.get(row.get(0, UUID.class));
            FeedbackType type = row.get(1, FeedbackType.class);
            long cnt = ((Number) row.get(2)).longValue();
            if (type == FeedbackType.POSITIVE) acc.fbPositive += cnt;
            else if (type == FeedbackType.SUGGESTION) acc.fbSuggestion += cnt;
            else if (type == FeedbackType.CONCERN) acc.fbConcern += cnt;
        }

        // 7. Last activity date (max entryDate across visible non-draft tasks, time entries, issues, feedback, shared notes)
        mergeMaxEntryDate(cb, Task.class, "assignee", TaskStatus.DRAFT, recruitIds, managerScopeId, accs);
        mergeMaxTimeEntryDate(cb, recruitIds, managerScopeId, accs);
        mergeMaxEntryDate(cb, Issue.class, "owner", IssueStatus.DRAFT, recruitIds, managerScopeId, accs);
        mergeMaxEntryDate(cb, Feedback.class, "owner", FeedbackStatus.DRAFT, recruitIds, managerScopeId, accs);
        mergeMaxSharedNoteDate(cb, recruitIds, managerScopeId, accs);

        List<TeamRollupRow> rows = recruits.stream()
                .map(r -> {
                    RollupAcc acc = accs.get(r.getId());
                    double pct = acc.tasksPublished == 0 ? 0.0
                            : Math.round((acc.tasksCompleted * 1000.0) / acc.tasksPublished) / 10.0;
                    return new TeamRollupRow(
                            r.getId(),
                            r.getName(),
                            r.getEmail(),
                            r.getDepartment() != null ? r.getDepartment().getName() : null,
                            r.getManager() != null ? r.getManager().getName() : null,
                            r.getRecruitSince(),
                            acc.tasksPublished,
                            acc.tasksCompleted,
                            pct,
                            acc.tasksBlocked,
                            acc.tasksOverdue,
                            acc.estimatedHours.setScale(2, RoundingMode.HALF_UP),
                            ProgressAggregator.minutesToHours(acc.loggedMinutes),
                            acc.openHighCriticalIssues,
                            acc.fbPositive,
                            acc.fbSuggestion,
                            acc.fbConcern,
                            acc.lastActivityDate
                    );
                })
                .sorted(Comparator
                        .comparing(TeamRollupRow::managerName, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))
                        .thenComparing(TeamRollupRow::recruitName, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)))
                .toList();

        return new TeamRollupResponse(from, to, now, rows);
    }

    @Transactional(readOnly = true)
    public OpenRisksResponse getOpenRisks(
            AuthenticatedUser currentUser,
            UUID recruitId,
            UUID managerId,
            UUID departmentId,
            LocalDate from,
            LocalDate to
    ) {
        requireManagerOrAdmin(currentUser);
        validateDateRange(from, to);
        List<User> recruits = loadScopedRecruits(currentUser, recruitId, managerId, departmentId);
        Instant now = businessTime.now();
        if (recruits.isEmpty()) {
            return new OpenRisksResponse(from, to, now, List.of());
        }

        UUID managerScopeId = currentUser.role() == UserRole.MANAGER ? currentUser.id() : null;
        List<UUID> recruitIds = recruits.stream().map(User::getId).toList();
        LocalDate today = businessTime.today();
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();

        // Fetch all open issues in scope (filtered by date range if provided)
        CriteriaQuery<Issue> issueQ = cb.createQuery(Issue.class);
        Root<Issue> root = issueQ.from(Issue.class);
        root.fetch("owner", JoinType.INNER).fetch("manager", JoinType.LEFT);
        List<Predicate> preds = new ArrayList<>();
        preds.add(root.get("owner").get("id").in(recruitIds));
        preds.add(root.get("status").in(IssueStatus.OPEN, IssueStatus.IN_PROGRESS));
        if (managerScopeId != null) {
            preds.add(cb.equal(root.get("manager").get("id"), managerScopeId));
        }
        addDatePredicates(cb, root, from, to, preds);
        issueQ.select(root).where(preds.toArray(Predicate[]::new));
        List<Issue> openIssues = entityManager.createQuery(issueQ).getResultList();
        if (openIssues.isEmpty()) {
            return new OpenRisksResponse(from, to, now, List.of());
        }

        // Fetch linked BLOCKED tasks for these open issues in a single query
        List<UUID> issueIds = openIssues.stream().map(Issue::getId).toList();
        CriteriaQuery<Tuple> linkQ = cb.createTupleQuery();
        Root<TaskIssueLink> linkRoot = linkQ.from(TaskIssueLink.class);
        Join<TaskIssueLink, Task> linkedTask = linkRoot.join("task");
        linkQ.multiselect(linkRoot.get("issue").get("id"), linkedTask.get("title"))
                .where(
                        linkRoot.get("issue").get("id").in(issueIds),
                        cb.equal(linkedTask.get("status"), TaskStatus.BLOCKED)
                );
        Map<UUID, List<String>> blockedTasksByIssue = new HashMap<>();
        for (Tuple row : entityManager.createQuery(linkQ).getResultList()) {
            UUID issueId = row.get(0, UUID.class);
            String title = row.get(1, String.class);
            blockedTasksByIssue.computeIfAbsent(issueId, k -> new ArrayList<>()).add(title);
        }

        List<OpenRiskRow> rows = new ArrayList<>();
        for (Issue issue : openIssues) {
            List<String> blockedTitles = blockedTasksByIssue.getOrDefault(issue.getId(), List.of());
            boolean highOrCritical = issue.getSeverity() == IssueSeverity.HIGH
                    || issue.getSeverity() == IssueSeverity.CRITICAL;
            if (!highOrCritical && blockedTitles.isEmpty()) {
                continue;
            }
            LocalDate publishedDate = issue.getPublishedAt() != null
                    ? issue.getPublishedAt().atZone(businessTime.zone()).toLocalDate()
                    : issue.getEntryDate();
            long daysOpen = Math.max(0L, ChronoUnit.DAYS.between(publishedDate, today));
            User owner = issue.getOwner();
            rows.add(new OpenRiskRow(
                    issue.getId(),
                    owner.getId(),
                    owner.getName(),
                    owner.getManager() != null ? owner.getManager().getName() : null,
                    issue.getTitle(),
                    issue.getSeverity().name(),
                    issue.getStatus().name(),
                    publishedDate,
                    daysOpen,
                    blockedTitles.size(),
                    blockedTitles.stream().sorted(String.CASE_INSENSITIVE_ORDER).toList()
            ));
        }

        rows.sort(Comparator
                .comparingInt((OpenRiskRow r) -> severityRank(r.severity()))
                .thenComparing(Comparator.comparingLong(OpenRiskRow::daysOpen).reversed())
                .thenComparing(OpenRiskRow::title, String.CASE_INSENSITIVE_ORDER));

        return new OpenRisksResponse(from, to, now, rows);
    }

    @Transactional(readOnly = true)
    public FeedbackThemesResponse getFeedbackThemes(
            AuthenticatedUser currentUser,
            UUID recruitId,
            UUID managerId,
            UUID departmentId,
            LocalDate from,
            LocalDate to
    ) {
        requireManagerOrAdmin(currentUser);
        validateDateRange(from, to);
        List<User> recruits = loadScopedRecruits(currentUser, recruitId, managerId, departmentId);
        Instant now = businessTime.now();
        if (recruits.isEmpty()) {
            return new FeedbackThemesResponse(from, to, now, List.of());
        }

        Map<UUID, CohortDeptKey> recruitToKey = new HashMap<>();
        Map<CohortDeptKey, CohortAcc> byKey = new LinkedHashMap<>();
        for (User r : recruits) {
            String cohort = r.getRecruitSince() != null ? r.getRecruitSince().format(COHORT_FMT) : "Unknown";
            String dept = r.getDepartment() != null ? r.getDepartment().getName() : "Unassigned";
            CohortDeptKey key = new CohortDeptKey(cohort, dept);
            recruitToKey.put(r.getId(), key);
            byKey.computeIfAbsent(key, k -> new CohortAcc()).recruitCount++;
        }

        UUID managerScopeId = currentUser.role() == UserRole.MANAGER ? currentUser.id() : null;
        List<UUID> recruitIds = recruits.stream().map(User::getId).toList();
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<Tuple> cq = cb.createTupleQuery();
        Root<Feedback> root = cq.from(Feedback.class);
        List<Predicate> preds = new ArrayList<>();
        preds.add(root.get("owner").get("id").in(recruitIds));
        preds.add(cb.notEqual(root.get("status"), FeedbackStatus.DRAFT));
        if (managerScopeId != null) {
            preds.add(cb.equal(root.get("manager").get("id"), managerScopeId));
        }
        addDatePredicates(cb, root, from, to, preds);
        cq.multiselect(root.get("owner").get("id"), root.get("type"), root.get("status"), cb.count(root))
                .where(preds.toArray(Predicate[]::new))
                .groupBy(root.get("owner").get("id"), root.get("type"), root.get("status"));

        for (Tuple row : entityManager.createQuery(cq).getResultList()) {
            UUID ownerId = row.get(0, UUID.class);
            FeedbackType type = row.get(1, FeedbackType.class);
            FeedbackStatus status = row.get(2, FeedbackStatus.class);
            long cnt = ((Number) row.get(3)).longValue();
            CohortAcc acc = byKey.get(recruitToKey.get(ownerId));
            if (acc == null) continue;
            if (type == FeedbackType.POSITIVE) acc.positive += cnt;
            else if (type == FeedbackType.SUGGESTION) acc.suggestion += cnt;
            else if (type == FeedbackType.CONCERN) acc.concern += cnt;
            if (status == FeedbackStatus.SUBMITTED) acc.open += cnt;
            else if (status == FeedbackStatus.CLOSED) acc.closed += cnt;
        }

        List<FeedbackThemeRow> rows = byKey.entrySet().stream()
                .map(e -> {
                    CohortDeptKey k = e.getKey();
                    CohortAcc a = e.getValue();
                    long total = a.positive + a.suggestion + a.concern;
                    return new FeedbackThemeRow(
                            k.cohort(),
                            k.departmentName(),
                            a.recruitCount,
                            a.positive,
                            pct(a.positive, total),
                            a.suggestion,
                            pct(a.suggestion, total),
                            a.concern,
                            pct(a.concern, total),
                            a.open,
                            a.closed,
                            total
                    );
                })
                .sorted(Comparator
                        .comparing(FeedbackThemeRow::cohort, Comparator.reverseOrder())
                        .thenComparing(FeedbackThemeRow::departmentName, String.CASE_INSENSITIVE_ORDER))
                .toList();

        return new FeedbackThemesResponse(from, to, now, rows);
    }

    private void requireManagerOrAdmin(AuthenticatedUser currentUser) {
        if (currentUser.role() != UserRole.MANAGER && currentUser.role() != UserRole.ADMIN) {
            throw new ForbiddenException("FORBIDDEN", "Only Managers and Admins can access this management report.");
        }
    }

    private void validateDateRange(LocalDate from, LocalDate to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new BadRequestException("INVALID_DATE_RANGE", "Start date cannot be after end date.");
        }
    }

    private List<User> loadScopedRecruits(
            AuthenticatedUser currentUser, UUID recruitId, UUID managerId, UUID departmentId
    ) {
        if (recruitId != null) {
            recruitLookupService.assertRecruitInScope(
                    currentUser, recruitId, "You can only generate reports for recruits you manage."
            );
        }
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<User> cq = cb.createQuery(User.class);
        Root<User> root = cq.from(User.class);
        root.fetch("department", JoinType.LEFT);
        root.fetch("manager", JoinType.LEFT);

        List<Predicate> preds = new ArrayList<>();
        preds.add(cb.equal(root.get("role"), UserRole.RECRUIT));
        if (currentUser.role() == UserRole.MANAGER) {
            preds.add(cb.equal(root.get("manager").get("id"), currentUser.id()));
        } else {
            if (managerId != null) {
                preds.add(cb.equal(root.get("manager").get("id"), managerId));
            }
            if (departmentId != null) {
                preds.add(cb.equal(root.get("department").get("id"), departmentId));
            }
        }
        if (recruitId != null) {
            preds.add(cb.equal(root.get("id"), recruitId));
        }
        cq.select(root).where(preds.toArray(Predicate[]::new));
        return entityManager.createQuery(cq).getResultList();
    }

    private <T> void mergeMaxEntryDate(
            CriteriaBuilder cb,
            Class<T> entityClass,
            String recruitField,
            Object draftStatus,
            List<UUID> recruitIds,
            UUID managerScopeId,
            Map<UUID, RollupAcc> accs
    ) {
        CriteriaQuery<Tuple> cq = cb.createTupleQuery();
        Root<T> root = cq.from(entityClass);
        List<Predicate> preds = new ArrayList<>();
        preds.add(root.get(recruitField).get("id").in(recruitIds));
        preds.add(cb.notEqual(root.get("status"), draftStatus));
        if (managerScopeId != null) {
            preds.add(cb.equal(root.get("manager").get("id"), managerScopeId));
        }
        cq.multiselect(root.get(recruitField).get("id"), cb.greatest(root.<LocalDate>get("entryDate")))
                .where(preds.toArray(Predicate[]::new))
                .groupBy(root.get(recruitField).get("id"));
        for (Tuple row : entityManager.createQuery(cq).getResultList()) {
            UUID id = row.get(0, UUID.class);
            LocalDate d = row.get(1, LocalDate.class);
            if (d != null) {
                RollupAcc acc = accs.get(id);
                if (acc.lastActivityDate == null || d.isAfter(acc.lastActivityDate)) {
                    acc.lastActivityDate = d;
                }
            }
        }
    }

    private void mergeMaxTimeEntryDate(
            CriteriaBuilder cb, List<UUID> recruitIds, UUID managerScopeId, Map<UUID, RollupAcc> accs
    ) {
        CriteriaQuery<Tuple> cq = cb.createTupleQuery();
        Root<TimeEntry> root = cq.from(TimeEntry.class);
        Join<TimeEntry, Task> task = root.join("task");
        List<Predicate> preds = new ArrayList<>();
        preds.add(task.get("assignee").get("id").in(recruitIds));
        preds.add(cb.notEqual(task.get("status"), TaskStatus.DRAFT));
        if (managerScopeId != null) {
            preds.add(cb.equal(task.get("manager").get("id"), managerScopeId));
        }
        cq.multiselect(task.get("assignee").get("id"), cb.greatest(root.<LocalDate>get("entryDate")))
                .where(preds.toArray(Predicate[]::new))
                .groupBy(task.get("assignee").get("id"));
        for (Tuple row : entityManager.createQuery(cq).getResultList()) {
            UUID id = row.get(0, UUID.class);
            LocalDate d = row.get(1, LocalDate.class);
            if (d != null) {
                RollupAcc acc = accs.get(id);
                if (acc.lastActivityDate == null || d.isAfter(acc.lastActivityDate)) {
                    acc.lastActivityDate = d;
                }
            }
        }
    }

    private void mergeMaxSharedNoteDate(
            CriteriaBuilder cb, List<UUID> recruitIds, UUID managerScopeId, Map<UUID, RollupAcc> accs
    ) {
        CriteriaQuery<Tuple> cq = cb.createTupleQuery();
        Root<AdditionalNote> root = cq.from(AdditionalNote.class);
        List<Predicate> preds = new ArrayList<>();
        preds.add(root.get("owner").get("id").in(recruitIds));
        preds.add(cb.notEqual(root.get("status"), NoteStatus.PRIVATE));
        if (managerScopeId != null) {
            preds.add(cb.equal(root.get("manager").get("id"), managerScopeId));
        }
        cq.multiselect(root.get("owner").get("id"), cb.greatest(root.<LocalDate>get("entryDate")))
                .where(preds.toArray(Predicate[]::new))
                .groupBy(root.get("owner").get("id"));
        for (Tuple row : entityManager.createQuery(cq).getResultList()) {
            UUID id = row.get(0, UUID.class);
            LocalDate d = row.get(1, LocalDate.class);
            if (d != null) {
                RollupAcc acc = accs.get(id);
                if (acc.lastActivityDate == null || d.isAfter(acc.lastActivityDate)) {
                    acc.lastActivityDate = d;
                }
            }
        }
    }

    private static void addDatePredicates(
            CriteriaBuilder cb, Root<?> root, LocalDate from, LocalDate to, List<Predicate> preds
    ) {
        if (from != null) {
            preds.add(cb.greaterThanOrEqualTo(root.get("entryDate"), from));
        }
        if (to != null) {
            preds.add(cb.lessThanOrEqualTo(root.get("entryDate"), to));
        }
    }

    private static int severityRank(String severity) {
        return switch (severity) {
            case "CRITICAL" -> 0;
            case "HIGH" -> 1;
            case "MEDIUM" -> 2;
            default -> 3;
        };
    }

    private static double pct(long part, long total) {
        return total == 0 ? 0.0 : Math.round((part * 1000.0) / total) / 10.0;
    }

    private static final class RollupAcc {
        long tasksPublished, tasksCompleted, tasksBlocked, tasksOverdue;
        BigDecimal estimatedHours = BigDecimal.ZERO;
        long loggedMinutes;
        long openHighCriticalIssues;
        long fbPositive, fbSuggestion, fbConcern;
        LocalDate lastActivityDate;
    }

    private record CohortDeptKey(String cohort, String departmentName) {}

    private static final class CohortAcc {
        long recruitCount, positive, suggestion, concern, open, closed;
    }
}
