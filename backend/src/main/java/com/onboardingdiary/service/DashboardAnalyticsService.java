package com.onboardingdiary.service;

import com.onboardingdiary.config.BusinessTime;
import com.onboardingdiary.domain.Department;
import com.onboardingdiary.domain.Issue;
import com.onboardingdiary.domain.IssueStatus;
import com.onboardingdiary.domain.Task;
import com.onboardingdiary.domain.TaskCategory;
import com.onboardingdiary.domain.TaskStatus;
import com.onboardingdiary.domain.UserRole;
import com.onboardingdiary.dto.DashboardAnalyticsDtos.CategoryBreakdownRow;
import com.onboardingdiary.dto.DashboardAnalyticsDtos.DashboardCategoriesResponse;
import com.onboardingdiary.dto.DashboardAnalyticsDtos.DashboardOverdueBucketsResponse;
import com.onboardingdiary.dto.DashboardAnalyticsDtos.DashboardTrendsResponse;
import com.onboardingdiary.dto.DashboardAnalyticsDtos.IssueTrendPoint;
import com.onboardingdiary.dto.DashboardAnalyticsDtos.OverdueBucket;
import com.onboardingdiary.dto.DashboardAnalyticsDtos.PeriodGranularity;
import com.onboardingdiary.dto.DashboardAnalyticsDtos.TaskVelocityPoint;
import com.onboardingdiary.dto.DashboardAnalyticsDtos.TrendRangeMode;
import com.onboardingdiary.exception.BadRequestException;
import com.onboardingdiary.exception.ForbiddenException;
import com.onboardingdiary.security.AuthenticatedUser;
import com.onboardingdiary.service.PeriodBucketer.PeriodBucket;
import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class DashboardAnalyticsService {

    private static final double MILLIS_PER_DAY = 86_400_000.0;

    private final RecruitLookupService recruitLookupService;
    private final EntityManager entityManager;
    private final BusinessTime businessTime;
    private final PeriodBucketer periodBucketer;

    private record ScopeFilters(UUID recruitId, UUID departmentId) {
    }

    @Transactional(readOnly = true)
    public DashboardTrendsResponse getTrends(
            AuthenticatedUser currentUser,
            PeriodGranularity granularity,
            TrendRangeMode range,
            LocalDate dateFrom,
            LocalDate dateTo,
            UUID recruitId,
            UUID departmentId
    ) {
        ScopeFilters filters = resolveAndAuthorizeFilters(currentUser, recruitId, departmentId);
        PeriodGranularity resolvedGranularity = granularity != null ? granularity : PeriodGranularity.WEEK;

        Specification<Task> publishedTaskScope = publishedTaskScope(currentUser, filters);
        Specification<Issue> publishedIssueScope = publishedIssueScope(currentUser, filters);

        LocalDate today = businessTime.today();
        ZoneId zone = businessTime.zone();

        TrendRangeMode resolvedRange;
        LocalDate from;
        LocalDate to;
        if (dateFrom != null || dateTo != null) {
            resolvedRange = TrendRangeMode.CUSTOM;
            to = dateTo != null ? dateTo : today;
            if (dateFrom != null) {
                from = dateFrom;
            } else {
                LocalDate earliest = findEarliestEventDate(publishedTaskScope, publishedIssueScope, zone);
                from = earliest != null && !earliest.isAfter(to) ? earliest : to;
            }
        } else {
            resolvedRange = range != null ? range : TrendRangeMode.LAST_12_MONTHS;
            if (resolvedRange == TrendRangeMode.CUSTOM) {
                throw new BadRequestException("VALIDATION_ERROR", "Custom range requires date_from or date_to.");
            }
            to = today;
            if (resolvedRange == TrendRangeMode.ALL_TIME) {
                LocalDate earliest = findEarliestEventDate(publishedTaskScope, publishedIssueScope, zone);
                from = earliest != null && !earliest.isAfter(to) ? earliest : to;
            } else {
                from = today.minusMonths(12).plusDays(1);
            }
        }

        List<PeriodBucket> buckets = periodBucketer.buildBuckets(from, to, today, resolvedGranularity);
        Instant startInstant = periodBucketer.rangeStartInstant(from, zone);
        Instant endExclusiveInstant = periodBucketer.rangeEndExclusiveInstant(to, zone);

        Map<LocalDate, Long> taskCreatedCounts = new HashMap<>();
        for (Instant createdAt : findTimestampsInRange(
                Task.class, publishedTaskScope, "createdAt", startInstant, endExclusiveInstant)) {
            LocalDate key = periodBucketer.bucketKey(createdAt, zone, resolvedGranularity);
            taskCreatedCounts.merge(key, 1L, Long::sum);
        }

        Map<LocalDate, Long> taskCompletedCounts = new HashMap<>();
        for (Instant completedAt : findTimestampsInRange(
                Task.class, publishedTaskScope, "completedAt", startInstant, endExclusiveInstant)) {
            LocalDate key = periodBucketer.bucketKey(completedAt, zone, resolvedGranularity);
            taskCompletedCounts.merge(key, 1L, Long::sum);
        }

        Map<LocalDate, Long> issueOpenedCounts = new HashMap<>();
        for (Instant publishedAt : findTimestampsInRange(
                Issue.class, publishedIssueScope, "publishedAt", startInstant, endExclusiveInstant)) {
            LocalDate key = periodBucketer.bucketKey(publishedAt, zone, resolvedGranularity);
            issueOpenedCounts.merge(key, 1L, Long::sum);
        }

        Map<LocalDate, Long> issueResolvedCounts = new HashMap<>();
        double totalResolveDays = 0.0;
        long resolvedWithPublishedCount = 0L;
        for (Object[] row : findResolvedIssueTimestamps(publishedIssueScope, startInstant, endExclusiveInstant)) {
            Instant publishedAt = (Instant) row[0];
            Instant resolvedAt = (Instant) row[1];
            LocalDate key = periodBucketer.bucketKey(resolvedAt, zone, resolvedGranularity);
            issueResolvedCounts.merge(key, 1L, Long::sum);
            if (publishedAt != null) {
                double days = Math.max(0.0, Duration.between(publishedAt, resolvedAt).toMillis() / MILLIS_PER_DAY);
                totalResolveDays += days;
                resolvedWithPublishedCount++;
            }
        }

        List<TaskVelocityPoint> velocityPoints = new ArrayList<>(buckets.size());
        List<IssueTrendPoint> issuePoints = new ArrayList<>(buckets.size());
        for (PeriodBucket bucket : buckets) {
            LocalDate key = bucket.periodStart();
            velocityPoints.add(new TaskVelocityPoint(
                    bucket.periodStart(),
                    bucket.periodEnd(),
                    bucket.label(),
                    bucket.partial(),
                    taskCreatedCounts.getOrDefault(key, 0L),
                    taskCompletedCounts.getOrDefault(key, 0L)
            ));
            issuePoints.add(new IssueTrendPoint(
                    bucket.periodStart(),
                    bucket.periodEnd(),
                    bucket.label(),
                    bucket.partial(),
                    issueOpenedCounts.getOrDefault(key, 0L),
                    issueResolvedCounts.getOrDefault(key, 0L)
            ));
        }

        Double averageDaysToResolve = resolvedWithPublishedCount > 0
                ? Math.round((totalResolveDays / resolvedWithPublishedCount) * 10.0) / 10.0
                : null;

        return new DashboardTrendsResponse(
                resolvedGranularity,
                resolvedRange,
                from,
                to,
                velocityPoints,
                issuePoints,
                averageDaysToResolve,
                resolvedWithPublishedCount
        );
    }

    @Transactional(readOnly = true)
    public DashboardCategoriesResponse getCategories(
            AuthenticatedUser currentUser,
            UUID recruitId,
            UUID departmentId,
            Integer limit
    ) {
        if (limit != null && limit <= 0) {
            throw new BadRequestException("VALIDATION_ERROR", "limit must be a positive integer.");
        }
        ScopeFilters filters = resolveAndAuthorizeFilters(currentUser, recruitId, departmentId);
        Specification<Task> publishedTaskScope = publishedTaskScope(currentUser, filters);

        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<Object[]> cq = cb.createQuery(Object[].class);
        Root<Task> root = cq.from(Task.class);
        Join<Task, TaskCategory> categoryJoin = root.join("category", JoinType.INNER);
        Join<TaskCategory, Department> deptJoin = categoryJoin.join("department", JoinType.LEFT);

        Predicate predicate = publishedTaskScope.toPredicate(root, cq, cb);
        cq.multiselect(
                categoryJoin.get("id"),
                categoryJoin.get("name"),
                deptJoin.get("name"),
                root.get("status"),
                cb.count(root)
        );
        if (predicate != null) {
            cq.where(predicate);
        }
        cq.groupBy(categoryJoin.get("id"), categoryJoin.get("name"), deptJoin.get("name"), root.get("status"));

        Map<UUID, CategoryAccumulator> accumulators = new LinkedHashMap<>();
        long totalTasks = 0L;
        for (Object[] row : entityManager.createQuery(cq).getResultList()) {
            UUID catId = (UUID) row[0];
            String catName = (String) row[1];
            String deptName = (String) row[2];
            TaskStatus status = (TaskStatus) row[3];
            long count = ((Number) row[4]).longValue();
            totalTasks += count;

            CategoryAccumulator acc = accumulators.computeIfAbsent(
                    catId,
                    id -> new CategoryAccumulator(id, catName, deptName == null ? "Global" : deptName)
            );
            acc.add(status, count);
        }

        List<CategoryBreakdownRow> sorted = accumulators.values().stream()
                .map(CategoryAccumulator::toRow)
                .sorted(Comparator.comparingLong(CategoryBreakdownRow::total).reversed()
                        .thenComparing(CategoryBreakdownRow::categoryName, String.CASE_INSENSITIVE_ORDER))
                .toList();

        int totalCategories = sorted.size();
        List<CategoryBreakdownRow> resultItems;
        if (limit != null && sorted.size() > limit) {
            List<CategoryBreakdownRow> folded = new ArrayList<>(limit + 1);
            folded.addAll(sorted.subList(0, limit));
            long otherTotal = 0;
            long otherTodo = 0;
            long otherInProgress = 0;
            long otherBlocked = 0;
            long otherCompleted = 0;
            for (int i = limit; i < sorted.size(); i++) {
                CategoryBreakdownRow r = sorted.get(i);
                otherTotal += r.total();
                otherTodo += r.todo();
                otherInProgress += r.inProgress();
                otherBlocked += r.blocked();
                otherCompleted += r.completed();
            }
            folded.add(new CategoryBreakdownRow(
                    null,
                    "Other",
                    "Multiple",
                    true,
                    otherTotal,
                    otherTodo,
                    otherInProgress,
                    otherBlocked,
                    otherCompleted,
                    DashboardService.completionPercent(otherCompleted, otherTotal)
            ));
            resultItems = folded;
        } else {
            resultItems = sorted;
        }

        return new DashboardCategoriesResponse(totalTasks, totalCategories, resultItems);
    }

    @Transactional(readOnly = true)
    public DashboardOverdueBucketsResponse getOverdueBuckets(
            AuthenticatedUser currentUser,
            UUID recruitId,
            UUID departmentId
    ) {
        ScopeFilters filters = resolveAndAuthorizeFilters(currentUser, recruitId, departmentId);
        Specification<Task> publishedTaskScope = publishedTaskScope(currentUser, filters);
        LocalDate today = businessTime.today();

        Specification<Task> overdueSpec = publishedTaskScope.and((root, cq, cb) -> cb.and(
                cb.notEqual(root.get("status"), TaskStatus.COMPLETED),
                cb.lessThan(root.get("dueDate"), today)
        ));

        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<LocalDate> cq = cb.createQuery(LocalDate.class);
        Root<Task> root = cq.from(Task.class);
        Predicate predicate = overdueSpec.toPredicate(root, cq, cb);
        cq.select(root.get("dueDate"));
        if (predicate != null) {
            cq.where(predicate);
        }

        long[] counts = new long[16];
        long total = 0L;
        for (LocalDate dueDate : entityManager.createQuery(cq).getResultList()) {
            long daysOverdue = ChronoUnit.DAYS.between(dueDate, today);
            if (daysOverdue < 1) {
                continue;
            }
            total++;
            if (daysOverdue <= 14) {
                counts[(int) daysOverdue - 1]++;
            } else if (daysOverdue <= 30) {
                counts[14]++;
            } else {
                counts[15]++;
            }
        }

        List<OverdueBucket> buckets = new ArrayList<>(16);
        for (int day = 1; day <= 14; day++) {
            String key = String.valueOf(day);
            buckets.add(new OverdueBucket(key, key, counts[day - 1]));
        }
        buckets.add(new OverdueBucket("15-30", "15–30", counts[14]));
        buckets.add(new OverdueBucket("31+", "31+", counts[15]));

        return new DashboardOverdueBucketsResponse(total, buckets);
    }

    private ScopeFilters resolveAndAuthorizeFilters(
            AuthenticatedUser currentUser,
            UUID recruitId,
            UUID departmentId
    ) {
        UserRole role = currentUser.role();
        if (role == UserRole.RECRUIT) {
            return new ScopeFilters(null, null);
        }
        if (role == UserRole.MANAGER) {
            recruitLookupService.assertRecruitInScope(
                    currentUser, recruitId, "You can only view the dashboard for recruits you manage."
            );
            return new ScopeFilters(recruitId, null);
        }
        if (role == UserRole.ADMIN) {
            return new ScopeFilters(recruitId, departmentId);
        }
        throw new ForbiddenException("FORBIDDEN", "You do not have access to the dashboard.");
    }

    private static Specification<Task> publishedTaskScope(AuthenticatedUser currentUser, ScopeFilters filters) {
        return DashboardService.<Task>scope(
                currentUser, filters.recruitId(), filters.departmentId(), TaskStatus.DRAFT, "assignee"
        ).and((root, cq, cb) -> cb.notEqual(root.get("status"), TaskStatus.DRAFT));
    }

    private static Specification<Issue> publishedIssueScope(AuthenticatedUser currentUser, ScopeFilters filters) {
        return DashboardService.<Issue>scope(
                currentUser, filters.recruitId(), filters.departmentId(), IssueStatus.DRAFT, "owner"
        ).and((root, cq, cb) -> cb.notEqual(root.get("status"), IssueStatus.DRAFT));
    }

    private LocalDate findEarliestEventDate(
            Specification<Task> taskScope,
            Specification<Issue> issueScope,
            ZoneId zone
    ) {
        Instant minTaskCreated = findMinTimestamp(Task.class, taskScope, "createdAt");
        Instant minCompleted = findMinTimestamp(Task.class, taskScope, "completedAt");
        Instant minPublished = findMinTimestamp(Issue.class, issueScope, "publishedAt");
        Instant minResolved = findMinTimestamp(Issue.class, issueScope, "resolvedAt");

        Instant earliest = minInstant(
                minInstant(minTaskCreated, minCompleted),
                minInstant(minPublished, minResolved)
        );
        return earliest != null ? earliest.atZone(zone).toLocalDate() : null;
    }

    private static Instant minInstant(Instant a, Instant b) {
        if (a == null) {
            return b;
        }
        if (b == null) {
            return a;
        }
        return a.isBefore(b) ? a : b;
    }

    private <T> Instant findMinTimestamp(Class<T> entityClass, Specification<T> spec, String field) {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<Instant> cq = cb.createQuery(Instant.class);
        Root<T> root = cq.from(entityClass);
        Predicate scopePred = spec.toPredicate(root, cq, cb);
        Predicate notNull = cb.isNotNull(root.get(field));
        cq.select(cb.least(root.<Instant>get(field)));
        cq.where(scopePred != null ? cb.and(scopePred, notNull) : notNull);
        return entityManager.createQuery(cq).getSingleResult();
    }

    private <T> List<Instant> findTimestampsInRange(
            Class<T> entityClass,
            Specification<T> spec,
            String field,
            Instant startInclusive,
            Instant endExclusive
    ) {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<Instant> cq = cb.createQuery(Instant.class);
        Root<T> root = cq.from(entityClass);
        Predicate scopePred = spec.toPredicate(root, cq, cb);
        Predicate rangePred = cb.and(
                cb.greaterThanOrEqualTo(root.get(field), startInclusive),
                cb.lessThan(root.get(field), endExclusive)
        );
        cq.select(root.get(field));
        cq.where(scopePred != null ? cb.and(scopePred, rangePred) : rangePred);
        return entityManager.createQuery(cq).getResultList();
    }

    private List<Object[]> findResolvedIssueTimestamps(
            Specification<Issue> spec,
            Instant startInclusive,
            Instant endExclusive
    ) {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<Object[]> cq = cb.createQuery(Object[].class);
        Root<Issue> root = cq.from(Issue.class);
        Predicate scopePred = spec.toPredicate(root, cq, cb);
        Predicate rangePred = cb.and(
                cb.greaterThanOrEqualTo(root.get("resolvedAt"), startInclusive),
                cb.lessThan(root.get("resolvedAt"), endExclusive)
        );
        cq.multiselect(root.get("publishedAt"), root.get("resolvedAt"));
        cq.where(scopePred != null ? cb.and(scopePred, rangePred) : rangePred);
        return entityManager.createQuery(cq).getResultList();
    }

    private static final class CategoryAccumulator {
        private final UUID id;
        private final String name;
        private final String scope;
        private long total;
        private long todo;
        private long inProgress;
        private long blocked;
        private long completed;

        private CategoryAccumulator(UUID id, String name, String scope) {
            this.id = id;
            this.name = name;
            this.scope = scope;
        }

        void add(TaskStatus status, long count) {
            total += count;
            switch (status) {
                case TODO -> todo += count;
                case IN_PROGRESS -> inProgress += count;
                case BLOCKED -> blocked += count;
                case COMPLETED -> completed += count;
                default -> { }
            }
        }

        CategoryBreakdownRow toRow() {
            return new CategoryBreakdownRow(
                    id,
                    name,
                    scope,
                    false,
                    total,
                    todo,
                    inProgress,
                    blocked,
                    completed,
                    DashboardService.completionPercent(completed, total)
            );
        }
    }
}
