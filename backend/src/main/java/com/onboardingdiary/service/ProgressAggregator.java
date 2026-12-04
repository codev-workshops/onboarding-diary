package com.onboardingdiary.service;

import com.onboardingdiary.config.BusinessTime;
import com.onboardingdiary.domain.Department;
import com.onboardingdiary.domain.Feedback;
import com.onboardingdiary.domain.FeedbackStatus;
import com.onboardingdiary.domain.FeedbackType;
import com.onboardingdiary.domain.Issue;
import com.onboardingdiary.domain.IssueSeverity;
import com.onboardingdiary.domain.IssueStatus;
import com.onboardingdiary.domain.Task;
import com.onboardingdiary.domain.TaskCategory;
import com.onboardingdiary.domain.TaskPriority;
import com.onboardingdiary.domain.TaskStatus;
import com.onboardingdiary.domain.TimeEntry;
import com.onboardingdiary.domain.User;
import com.onboardingdiary.domain.UserRole;
import com.onboardingdiary.dto.ChecklistDtos.ChecklistProgressDto;
import com.onboardingdiary.dto.DashboardAnalyticsDtos.CategoryBreakdownRow;
import com.onboardingdiary.dto.ManagementReportDtos.RecruitProgressSummaryResponse;
import com.onboardingdiary.exception.BadRequestException;
import com.onboardingdiary.exception.ForbiddenException;
import com.onboardingdiary.exception.NotFoundException;
import com.onboardingdiary.repository.UserRepository;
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
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Single source of truth (ADR-38) for a recruit's Progress Summary figures,
 * used by both GET /api/reports/recruit-progress/{recruitId} and CSV export.
 */
@Service
@RequiredArgsConstructor
public class ProgressAggregator {

    private final EntityManager entityManager;
    private final UserRepository userRepository;
    private final ChecklistProgressService checklistProgressService;
    private final BusinessTime businessTime;

    @Transactional(readOnly = true)
    public RecruitProgressSummaryResponse forRecruit(
            AuthenticatedUser currentUser,
            UUID recruitId,
            LocalDate from,
            LocalDate to
    ) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new BadRequestException("INVALID_DATE_RANGE", "Start date cannot be after end date.");
        }
        User recruit = resolveScopedRecruit(currentUser, recruitId);
        LocalDate today = businessTime.today();
        Instant now = businessTime.now();

        UUID managerScopeId = currentUser.role() == UserRole.MANAGER ? currentUser.id() : null;

        // 1. Tasks in date range (published only)
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<Tuple> taskStatusQ = cb.createTupleQuery();
        Root<Task> taskRoot = taskStatusQ.from(Task.class);
        List<Predicate> taskRangePreds = buildTaskBasePredicates(cb, taskRoot, recruit.getId(), managerScopeId, from, to);
        taskStatusQ.multiselect(
                taskRoot.get("status"),
                cb.count(taskRoot),
                cb.sum(cb.coalesce(taskRoot.get("estimateHours"), BigDecimal.ZERO))
        ).where(taskRangePreds.toArray(Predicate[]::new)).groupBy(taskRoot.get("status"));

        long totalTasks = 0;
        long completedTasks = 0;
        BigDecimal estimatedHours = BigDecimal.ZERO;
        for (Tuple row : entityManager.createQuery(taskStatusQ).getResultList()) {
            TaskStatus status = row.get(0, TaskStatus.class);
            long count = ((Number) row.get(1)).longValue();
            BigDecimal est = toBigDecimal(row.get(2));
            totalTasks += count;
            if (status == TaskStatus.COMPLETED) {
                completedTasks += count;
            }
            estimatedHours = estimatedHours.add(est);
        }
        double completionPercent = totalTasks == 0 ? 0.0
                : Math.round((completedTasks * 1000.0) / totalTasks) / 10.0;

        // 2. Current-state Blocked and Overdue tasks (always as of now, matching Dashboard cards)
        long blockedTasks = countCurrentBlocked(cb, recruit.getId(), managerScopeId);
        long overdueTasks = countCurrentOverdue(cb, recruit.getId(), managerScopeId, today);

        // 3. Logged hours on published tasks in date range
        BigDecimal loggedHours = sumLoggedHours(cb, recruit.getId(), managerScopeId, from, to);

        // 4. Tasks by category in date range
        List<CategoryBreakdownRow> tasksByCategory = queryTasksByCategory(cb, recruit.getId(), managerScopeId, from, to);

        // 5. Tasks by priority in date range
        Map<String, Long> tasksByPriority = queryTasksByPriority(cb, recruit.getId(), managerScopeId, from, to);

        // 6. Open issues by severity (current-state, matching Dashboard pie) + Issues by status in range + Avg days to resolve
        Map<String, Long> issuesBySeverity = queryOpenIssuesBySeverity(cb, recruit.getId(), managerScopeId);
        Map<String, Long> issuesByStatus = queryIssuesByStatus(cb, recruit.getId(), managerScopeId, from, to);
        ResolutionStats resolutionStats = queryResolutionStats(cb, recruit.getId(), managerScopeId, from, to);

        // 7. Feedback by type in date range
        Map<String, Long> feedbackByType = queryFeedbackByType(cb, recruit.getId(), managerScopeId, from, to);

        // 8. Checklist progress
        List<ChecklistProgressDto> checklists = checklistProgressService.getProgressForRecruit(currentUser, recruit.getId());

        return new RecruitProgressSummaryResponse(
                recruit.getId(),
                recruit.getName(),
                recruit.getEmail(),
                recruit.getDepartment() != null ? recruit.getDepartment().getName() : null,
                recruit.getManager() != null ? recruit.getManager().getName() : null,
                recruit.getRecruitSince(),
                from,
                to,
                now,
                totalTasks,
                completedTasks,
                completionPercent,
                blockedTasks,
                overdueTasks,
                estimatedHours.setScale(2, RoundingMode.HALF_UP),
                loggedHours,
                tasksByCategory,
                tasksByPriority,
                issuesBySeverity,
                issuesByStatus,
                resolutionStats.buckets(),
                resolutionStats.averageDays(),
                resolutionStats.resolvedCount(),
                feedbackByType,
                checklists
        );
    }

    private User resolveScopedRecruit(AuthenticatedUser currentUser, UUID recruitId) {
        if (currentUser.role() == UserRole.RECRUIT) {
            if (!currentUser.id().equals(recruitId)) {
                throw new ForbiddenException("FORBIDDEN", "Recruits can only view their own progress summary.");
            }
            return userRepository.findWithRelationsById(recruitId)
                    .orElseThrow(() -> new NotFoundException("USER_NOT_FOUND", "Recruit not found."));
        }
        if (currentUser.role() == UserRole.MANAGER) {
            User recruit = userRepository.findWithRelationsById(recruitId)
                    .orElseThrow(() -> new ForbiddenException(
                            "RECRUIT_NOT_IN_SCOPE", "You can only view progress summaries for recruits you manage."
                    ));
            if (recruit.getRole() != UserRole.RECRUIT
                    || recruit.getManager() == null
                    || !recruit.getManager().getId().equals(currentUser.id())) {
                throw new ForbiddenException(
                        "RECRUIT_NOT_IN_SCOPE", "You can only view progress summaries for recruits you manage."
                );
            }
            return recruit;
        }
        if (currentUser.role() == UserRole.ADMIN) {
            User recruit = userRepository.findWithRelationsById(recruitId)
                    .orElseThrow(() -> new NotFoundException("USER_NOT_FOUND", "Recruit not found."));
            if (recruit.getRole() != UserRole.RECRUIT) {
                throw new NotFoundException("USER_NOT_FOUND", "Recruit not found.");
            }
            return recruit;
        }
        throw new ForbiddenException("FORBIDDEN", "You do not have access to reports.");
    }

    private List<Predicate> buildTaskBasePredicates(
            CriteriaBuilder cb, Root<Task> root, UUID recruitId, UUID managerScopeId, LocalDate from, LocalDate to
    ) {
        List<Predicate> preds = new ArrayList<>();
        preds.add(cb.equal(root.get("assignee").get("id"), recruitId));
        preds.add(cb.notEqual(root.get("status"), TaskStatus.DRAFT));
        if (managerScopeId != null) {
            preds.add(cb.equal(root.get("manager").get("id"), managerScopeId));
        }
        if (from != null) {
            preds.add(cb.greaterThanOrEqualTo(root.get("entryDate"), from));
        }
        if (to != null) {
            preds.add(cb.lessThanOrEqualTo(root.get("entryDate"), to));
        }
        return preds;
    }

    private long countCurrentBlocked(CriteriaBuilder cb, UUID recruitId, UUID managerScopeId) {
        CriteriaQuery<Long> cq = cb.createQuery(Long.class);
        Root<Task> root = cq.from(Task.class);
        List<Predicate> preds = new ArrayList<>();
        preds.add(cb.equal(root.get("assignee").get("id"), recruitId));
        preds.add(cb.equal(root.get("status"), TaskStatus.BLOCKED));
        if (managerScopeId != null) {
            preds.add(cb.equal(root.get("manager").get("id"), managerScopeId));
        }
        cq.select(cb.count(root)).where(preds.toArray(Predicate[]::new));
        return entityManager.createQuery(cq).getSingleResult();
    }

    private long countCurrentOverdue(CriteriaBuilder cb, UUID recruitId, UUID managerScopeId, LocalDate today) {
        CriteriaQuery<Long> cq = cb.createQuery(Long.class);
        Root<Task> root = cq.from(Task.class);
        List<Predicate> preds = new ArrayList<>();
        preds.add(cb.equal(root.get("assignee").get("id"), recruitId));
        preds.add(cb.notEqual(root.get("status"), TaskStatus.DRAFT));
        preds.add(cb.notEqual(root.get("status"), TaskStatus.COMPLETED));
        preds.add(cb.isNotNull(root.get("dueDate")));
        preds.add(cb.lessThan(root.get("dueDate"), today));
        if (managerScopeId != null) {
            preds.add(cb.equal(root.get("manager").get("id"), managerScopeId));
        }
        cq.select(cb.count(root)).where(preds.toArray(Predicate[]::new));
        return entityManager.createQuery(cq).getSingleResult();
    }

    private BigDecimal sumLoggedHours(
            CriteriaBuilder cb, UUID recruitId, UUID managerScopeId, LocalDate from, LocalDate to
    ) {
        CriteriaQuery<Long> cq = cb.createQuery(Long.class);
        Root<TimeEntry> root = cq.from(TimeEntry.class);
        Join<TimeEntry, Task> task = root.join("task");
        List<Predicate> preds = new ArrayList<>();
        preds.add(cb.equal(task.get("assignee").get("id"), recruitId));
        preds.add(cb.notEqual(task.get("status"), TaskStatus.DRAFT));
        if (managerScopeId != null) {
            preds.add(cb.equal(task.get("manager").get("id"), managerScopeId));
        }
        if (from != null) {
            preds.add(cb.greaterThanOrEqualTo(root.get("entryDate"), from));
        }
        if (to != null) {
            preds.add(cb.lessThanOrEqualTo(root.get("entryDate"), to));
        }
        cq.select(cb.coalesce(cb.sumAsLong(root.get("minutes")), 0L)).where(preds.toArray(Predicate[]::new));
        Long minutes = entityManager.createQuery(cq).getSingleResult();
        return minutesToHours(minutes != null ? minutes : 0L);
    }

    private List<CategoryBreakdownRow> queryTasksByCategory(
            CriteriaBuilder cb, UUID recruitId, UUID managerScopeId, LocalDate from, LocalDate to
    ) {
        CriteriaQuery<Tuple> cq = cb.createTupleQuery();
        Root<Task> root = cq.from(Task.class);
        Join<Task, TaskCategory> cat = root.join("category");
        Join<TaskCategory, Department> dept = cat.join("department", JoinType.LEFT);
        List<Predicate> preds = buildTaskBasePredicates(cb, root, recruitId, managerScopeId, from, to);

        cq.multiselect(cat.get("id"), cat.get("name"), dept.get("name"), root.get("status"), cb.count(root))
                .where(preds.toArray(Predicate[]::new))
                .groupBy(cat.get("id"), cat.get("name"), dept.get("name"), root.get("status"));

        Map<UUID, CategoryAcc> byCat = new LinkedHashMap<>();
        for (Tuple row : entityManager.createQuery(cq).getResultList()) {
            UUID catId = row.get(0, UUID.class);
            String catName = row.get(1, String.class);
            String deptName = row.get(2, String.class);
            TaskStatus status = row.get(3, TaskStatus.class);
            long count = ((Number) row.get(4)).longValue();
            CategoryAcc acc = byCat.computeIfAbsent(catId, id -> new CategoryAcc(id, catName, deptName != null ? deptName : "Global"));
            acc.add(status, count);
        }
        return byCat.values().stream()
                .map(CategoryAcc::toRow)
                .sorted(Comparator.comparingLong(CategoryBreakdownRow::total).reversed()
                        .thenComparing(CategoryBreakdownRow::categoryName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    private Map<String, Long> queryTasksByPriority(
            CriteriaBuilder cb, UUID recruitId, UUID managerScopeId, LocalDate from, LocalDate to
    ) {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (TaskPriority p : TaskPriority.values()) {
            counts.put(p.name(), 0L);
        }
        CriteriaQuery<Tuple> cq = cb.createTupleQuery();
        Root<Task> root = cq.from(Task.class);
        List<Predicate> preds = buildTaskBasePredicates(cb, root, recruitId, managerScopeId, from, to);
        cq.multiselect(root.get("priority"), cb.count(root))
                .where(preds.toArray(Predicate[]::new))
                .groupBy(root.get("priority"));
        for (Tuple row : entityManager.createQuery(cq).getResultList()) {
            TaskPriority p = row.get(0, TaskPriority.class);
            if (p != null) {
                counts.put(p.name(), ((Number) row.get(1)).longValue());
            }
        }
        return counts;
    }

    private Map<String, Long> queryOpenIssuesBySeverity(CriteriaBuilder cb, UUID recruitId, UUID managerScopeId) {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (IssueSeverity s : IssueSeverity.values()) {
            counts.put(s.name(), 0L);
        }
        CriteriaQuery<Tuple> cq = cb.createTupleQuery();
        Root<Issue> root = cq.from(Issue.class);
        List<Predicate> preds = new ArrayList<>();
        preds.add(cb.equal(root.get("owner").get("id"), recruitId));
        preds.add(root.get("status").in(IssueStatus.OPEN, IssueStatus.IN_PROGRESS));
        if (managerScopeId != null) {
            preds.add(cb.equal(root.get("manager").get("id"), managerScopeId));
        }
        cq.multiselect(root.get("severity"), cb.count(root))
                .where(preds.toArray(Predicate[]::new))
                .groupBy(root.get("severity"));
        for (Tuple row : entityManager.createQuery(cq).getResultList()) {
            IssueSeverity s = row.get(0, IssueSeverity.class);
            if (s != null) {
                counts.put(s.name(), ((Number) row.get(1)).longValue());
            }
        }
        return counts;
    }

    private Map<String, Long> queryIssuesByStatus(
            CriteriaBuilder cb, UUID recruitId, UUID managerScopeId, LocalDate from, LocalDate to
    ) {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (IssueStatus s : IssueStatus.values()) {
            if (s != IssueStatus.DRAFT) {
                counts.put(s.name(), 0L);
            }
        }
        CriteriaQuery<Tuple> cq = cb.createTupleQuery();
        Root<Issue> root = cq.from(Issue.class);
        List<Predicate> preds = new ArrayList<>();
        preds.add(cb.equal(root.get("owner").get("id"), recruitId));
        preds.add(cb.notEqual(root.get("status"), IssueStatus.DRAFT));
        if (managerScopeId != null) {
            preds.add(cb.equal(root.get("manager").get("id"), managerScopeId));
        }
        if (from != null) {
            preds.add(cb.greaterThanOrEqualTo(root.get("entryDate"), from));
        }
        if (to != null) {
            preds.add(cb.lessThanOrEqualTo(root.get("entryDate"), to));
        }
        cq.multiselect(root.get("status"), cb.count(root))
                .where(preds.toArray(Predicate[]::new))
                .groupBy(root.get("status"));
        for (Tuple row : entityManager.createQuery(cq).getResultList()) {
            IssueStatus s = row.get(0, IssueStatus.class);
            if (s != null && s != IssueStatus.DRAFT) {
                counts.put(s.name(), ((Number) row.get(1)).longValue());
            }
        }
        return counts;
    }

    private record ResolutionStats(Double averageDays, long resolvedCount, Map<String, Long> buckets) {}

    private static Map<String, Long> emptyResolutionBuckets() {
        Map<String, Long> buckets = new LinkedHashMap<>();
        buckets.put("UNDER_1_DAY", 0L);
        buckets.put("DAYS_1_3", 0L);
        buckets.put("DAYS_4_7", 0L);
        buckets.put("DAYS_8_PLUS", 0L);
        return buckets;
    }

    private ResolutionStats queryResolutionStats(
            CriteriaBuilder cb, UUID recruitId, UUID managerScopeId, LocalDate from, LocalDate to
    ) {
        Map<String, Long> buckets = emptyResolutionBuckets();
        CriteriaQuery<Tuple> cq = cb.createTupleQuery();
        Root<Issue> root = cq.from(Issue.class);
        List<Predicate> preds = new ArrayList<>();
        preds.add(cb.equal(root.get("owner").get("id"), recruitId));
        preds.add(cb.notEqual(root.get("status"), IssueStatus.DRAFT));
        preds.add(cb.isNotNull(root.get("publishedAt")));
        preds.add(cb.isNotNull(root.get("resolvedAt")));
        if (managerScopeId != null) {
            preds.add(cb.equal(root.get("manager").get("id"), managerScopeId));
        }
        if (from != null) {
            preds.add(cb.greaterThanOrEqualTo(root.get("entryDate"), from));
        }
        if (to != null) {
            preds.add(cb.lessThanOrEqualTo(root.get("entryDate"), to));
        }
        cq.multiselect(root.get("publishedAt"), root.get("resolvedAt")).where(preds.toArray(Predicate[]::new));
        List<Tuple> rows = entityManager.createQuery(cq).getResultList();
        if (rows.isEmpty()) {
            return new ResolutionStats(null, 0, buckets);
        }
        double totalDays = 0.0;
        long valid = 0;
        for (Tuple row : rows) {
            Instant pub = row.get(0, Instant.class);
            Instant res = row.get(1, Instant.class);
            if (pub != null && res != null && !res.isBefore(pub)) {
                double days = Duration.between(pub, res).toSeconds() / 86400.0;
                totalDays += days;
                valid++;
                String bucketKey;
                if (days < 1.0) {
                    bucketKey = "UNDER_1_DAY";
                } else if (days <= 3.0) {
                    bucketKey = "DAYS_1_3";
                } else if (days <= 7.0) {
                    bucketKey = "DAYS_4_7";
                } else {
                    bucketKey = "DAYS_8_PLUS";
                }
                buckets.merge(bucketKey, 1L, Long::sum);
            }
        }
        if (valid == 0) {
            return new ResolutionStats(null, 0, buckets);
        }
        double avg = Math.round((totalDays / valid) * 10.0) / 10.0;
        return new ResolutionStats(avg, valid, buckets);
    }

    private Map<String, Long> queryFeedbackByType(
            CriteriaBuilder cb, UUID recruitId, UUID managerScopeId, LocalDate from, LocalDate to
    ) {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (FeedbackType t : FeedbackType.values()) {
            counts.put(t.name(), 0L);
        }
        CriteriaQuery<Tuple> cq = cb.createTupleQuery();
        Root<Feedback> root = cq.from(Feedback.class);
        List<Predicate> preds = new ArrayList<>();
        preds.add(cb.equal(root.get("owner").get("id"), recruitId));
        preds.add(cb.notEqual(root.get("status"), FeedbackStatus.DRAFT));
        if (managerScopeId != null) {
            preds.add(cb.equal(root.get("manager").get("id"), managerScopeId));
        }
        if (from != null) {
            preds.add(cb.greaterThanOrEqualTo(root.get("entryDate"), from));
        }
        if (to != null) {
            preds.add(cb.lessThanOrEqualTo(root.get("entryDate"), to));
        }
        cq.multiselect(root.get("type"), cb.count(root))
                .where(preds.toArray(Predicate[]::new))
                .groupBy(root.get("type"));
        for (Tuple row : entityManager.createQuery(cq).getResultList()) {
            FeedbackType t = row.get(0, FeedbackType.class);
            if (t != null) {
                counts.put(t.name(), ((Number) row.get(1)).longValue());
            }
        }
        return counts;
    }

    static BigDecimal minutesToHours(long minutes) {
        return BigDecimal.valueOf(minutes)
                .divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP);
    }

    static BigDecimal toBigDecimal(Object val) {
        if (val == null) return BigDecimal.ZERO;
        if (val instanceof BigDecimal bd) return bd;
        return new BigDecimal(val.toString());
    }

    private static final class CategoryAcc {
        final UUID id;
        final String name;
        final String scope;
        long todo, inProgress, blocked, completed;

        CategoryAcc(UUID id, String name, String scope) {
            this.id = id;
            this.name = name;
            this.scope = scope;
        }

        void add(TaskStatus s, long count) {
            switch (s) {
                case TODO -> todo += count;
                case IN_PROGRESS -> inProgress += count;
                case BLOCKED -> blocked += count;
                case COMPLETED -> completed += count;
                case DRAFT -> {}
            }
        }

        CategoryBreakdownRow toRow() {
            long total = todo + inProgress + blocked + completed;
            int pct = total == 0 ? 0 : (int) Math.round((completed * 100.0) / total);
            return new CategoryBreakdownRow(id, name, scope, false, total, todo, inProgress, blocked, completed, pct);
        }
    }
}
