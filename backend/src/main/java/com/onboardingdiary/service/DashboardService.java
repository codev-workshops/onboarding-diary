package com.onboardingdiary.service;

import com.onboardingdiary.config.BusinessTime;
import com.onboardingdiary.domain.AdditionalNote;
import com.onboardingdiary.domain.Feedback;
import com.onboardingdiary.domain.FeedbackStatus;
import com.onboardingdiary.domain.Issue;
import com.onboardingdiary.domain.IssueSeverity;
import com.onboardingdiary.domain.IssueStatus;
import com.onboardingdiary.domain.NoteStatus;
import com.onboardingdiary.domain.ScopedDiaryEntry;
import com.onboardingdiary.domain.Task;
import com.onboardingdiary.domain.TaskPriority;
import com.onboardingdiary.domain.TaskStatus;
import com.onboardingdiary.domain.User;
import com.onboardingdiary.domain.UserRole;
import com.onboardingdiary.dto.DashboardResponse;
import com.onboardingdiary.dto.DashboardResponse.EntrySummary;
import com.onboardingdiary.dto.DashboardResponse.IssueSummary;
import com.onboardingdiary.dto.DashboardResponse.RecentEntry;
import com.onboardingdiary.dto.DashboardResponse.SmtpWarning;
import com.onboardingdiary.dto.DashboardResponse.SystemCounters;
import com.onboardingdiary.dto.DashboardResponse.TaskSummary;
import com.onboardingdiary.dto.TagCountDto;
import com.onboardingdiary.exception.ForbiddenException;
import com.onboardingdiary.repository.AdditionalNoteRepository;
import com.onboardingdiary.repository.FeedbackRepository;
import com.onboardingdiary.repository.IssueRepository;
import com.onboardingdiary.repository.TaskRepository;
import com.onboardingdiary.repository.UserRepository;
import com.onboardingdiary.security.AuthenticatedUser;
import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class DashboardService {

    static final int RECENT_ENTRIES_LIMIT = 10;
    static final int TAG_CLOUD_LIMIT = 30;

    private static final PageRequest RECENT_PAGE = PageRequest.of(
            0, RECENT_ENTRIES_LIMIT, Sort.by(Sort.Order.desc("updatedAt"), Sort.Order.desc("createdAt"))
    );

    private final TaskRepository taskRepository;
    private final IssueRepository issueRepository;
    private final FeedbackRepository feedbackRepository;
    private final AdditionalNoteRepository noteRepository;
    private final UserRepository userRepository;
    private final RecruitLookupService recruitLookupService;
    private final EntityManager entityManager;
    private final AdminNotificationService notificationService;
    private final SmtpHealthMonitor smtpHealthMonitor;
    private final BusinessTime businessTime;

    @Transactional(readOnly = true)
    public DashboardResponse getDashboard(AuthenticatedUser currentUser, UUID recruitId, UUID departmentId) {
        UserRole role = currentUser.role();
        if (role == UserRole.RECRUIT) {
            recruitId = null;
            departmentId = null;
        } else if (role == UserRole.MANAGER) {
            departmentId = null;
            recruitLookupService.assertRecruitInScope(
                    currentUser, recruitId, "You can only view the dashboard for recruits you manage."
            );
        } else if (role != UserRole.ADMIN) {
            throw new ForbiddenException("FORBIDDEN", "You do not have access to the dashboard.");
        }
        boolean recruitView = role == UserRole.RECRUIT;

        Specification<Task> taskScope = scope(currentUser, recruitId, departmentId, TaskStatus.DRAFT, "assignee");
        Specification<Issue> issueScope = scope(currentUser, recruitId, departmentId, IssueStatus.DRAFT, "owner");
        Specification<Feedback> feedbackScope = scope(currentUser, recruitId, departmentId, FeedbackStatus.DRAFT, "owner");
        Specification<AdditionalNote> noteScope = scope(currentUser, recruitId, departmentId, NoteStatus.PRIVATE, "owner");

        Map<TaskStatus, Long> taskStatuses = countGrouped(Task.class, taskScope, "status", TaskStatus.class);
        long taskDrafts = recruitView ? taskStatuses.get(TaskStatus.DRAFT) : 0;
        long taskTotal = sum(taskStatuses) - taskDrafts;
        long taskCompleted = taskStatuses.get(TaskStatus.COMPLETED);
        Map<TaskPriority, Long> priorities = countGrouped(
                Task.class, taskScope.and(statusNot(TaskStatus.DRAFT)), "priority", TaskPriority.class
        );
        Map<TaskPriority, Long> blockedPriorities = countGrouped(
                Task.class,
                taskScope.and((root, cq, cb) -> cb.equal(root.get("status"), TaskStatus.BLOCKED)),
                "priority",
                TaskPriority.class
        );
        long overdueTasks = taskRepository.count(taskScope.and(statusNot(TaskStatus.DRAFT)).and((root, cq, cb) -> cb.and(
                cb.notEqual(root.get("status"), TaskStatus.COMPLETED),
                cb.lessThan(root.get("dueDate"), businessTime.today()))));
        TaskSummary tasks = new TaskSummary(
                taskTotal,
                taskCompleted,
                completionPercent(taskCompleted, taskTotal),
                taskDrafts,
                taskStatuses.get(TaskStatus.BLOCKED),
                overdueTasks,
                toLabelMap(priorities),
                toLabelMap(blockedPriorities)
        );

        Map<IssueStatus, Long> issueStatuses = countGrouped(Issue.class, issueScope, "status", IssueStatus.class);
        long issueDrafts = recruitView ? issueStatuses.get(IssueStatus.DRAFT) : 0;
        long openIssues = issueStatuses.get(IssueStatus.OPEN) + issueStatuses.get(IssueStatus.IN_PROGRESS);
        Specification<Issue> openIssueSpec = issueScope.and((root, cq, cb) ->
                root.get("status").in(IssueStatus.OPEN, IssueStatus.IN_PROGRESS));
        Map<IssueSeverity, Long> severities = countGrouped(Issue.class, openIssueSpec, "severity", IssueSeverity.class);
        IssueSummary issues = new IssueSummary(
                sum(issueStatuses) - issueDrafts,
                openIssues,
                issueDrafts,
                toLabelMap(severities)
        );

        Map<FeedbackStatus, Long> feedbackStatuses = countGrouped(
                Feedback.class, feedbackScope, "status", FeedbackStatus.class
        );
        long feedbackDrafts = recruitView ? feedbackStatuses.get(FeedbackStatus.DRAFT) : 0;
        EntrySummary feedback = new EntrySummary(sum(feedbackStatuses) - feedbackDrafts, feedbackDrafts);

        Map<NoteStatus, Long> noteStatuses = countGrouped(AdditionalNote.class, noteScope, "status", NoteStatus.class);
        long privateNotes = recruitView ? noteStatuses.get(NoteStatus.PRIVATE) : 0;
        EntrySummary notes = new EntrySummary(sum(noteStatuses) - privateNotes, privateNotes);

        List<RecentEntry> recent = new ArrayList<>();
        taskRepository.findAll(taskScope, RECENT_PAGE)
                .forEach(t -> recent.add(toRecent("TASK", t, t.getAssignee(), t.getTitle(), t.getStatus().name())));
        issueRepository.findAll(issueScope, RECENT_PAGE)
                .forEach(i -> recent.add(toRecent("ISSUE", i, i.getOwner(), i.getTitle(), i.getStatus().name())));
        feedbackRepository.findAll(feedbackScope, RECENT_PAGE)
                .forEach(f -> recent.add(toRecent("FEEDBACK", f, f.getOwner(), f.getSubject(), f.getStatus().name())));
        noteRepository.findAll(noteScope, RECENT_PAGE)
                .forEach(n -> recent.add(toRecent("NOTE", n, n.getOwner(), n.getTitle(), n.getStatus().name())));
        List<RecentEntry> recentEntries = recent.stream()
                .sorted(Comparator.comparing(RecentEntry::updatedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(RECENT_ENTRIES_LIMIT)
                .toList();

        SystemCounters system = role == UserRole.ADMIN ? systemCounters() : null;
        return new DashboardResponse(tasks, issues, feedback, notes, recentEntries, system);
    }

    @Transactional(readOnly = true)
    public List<TagCountDto> getTagCloud(AuthenticatedUser currentUser, UUID recruitId, UUID departmentId) {
        UserRole role = currentUser.role();
        if (role == UserRole.RECRUIT) {
            recruitId = null;
            departmentId = null;
        } else if (role == UserRole.MANAGER) {
            departmentId = null;
            recruitLookupService.assertRecruitInScope(
                    currentUser, recruitId, "You can only view the dashboard for recruits you manage."
            );
        } else if (role != UserRole.ADMIN) {
            throw new ForbiddenException("FORBIDDEN", "You do not have access to the dashboard.");
        }

        Specification<Task> taskScope = scope(currentUser, recruitId, departmentId, TaskStatus.DRAFT, "assignee");
        Specification<Issue> issueScope = scope(currentUser, recruitId, departmentId, IssueStatus.DRAFT, "owner");
        Specification<AdditionalNote> noteScope = scope(currentUser, recruitId, departmentId, NoteStatus.PRIVATE, "owner");

        Map<String, Long> totals = new HashMap<>();
        accumulateTagCounts(Task.class, taskScope, totals);
        accumulateTagCounts(Issue.class, issueScope, totals);
        accumulateTagCounts(AdditionalNote.class, noteScope, totals);

        return totals.entrySet().stream()
                .sorted(Comparator.<Map.Entry<String, Long>>comparingLong(Map.Entry::getValue)
                        .reversed()
                        .thenComparing(Map.Entry::getKey))
                .limit(TAG_CLOUD_LIMIT)
                .map(e -> new TagCountDto(e.getKey(), e.getValue()))
                .toList();
    }

    private <T> void accumulateTagCounts(Class<T> entityClass, Specification<T> spec, Map<String, Long> totals) {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<Object[]> cq = cb.createQuery(Object[].class);
        Root<T> root = cq.from(entityClass);
        Join<T, String> tagJoin = root.join("tags");
        Predicate predicate = spec.toPredicate(root, cq, cb);
        cq.multiselect(tagJoin, cb.count(root));
        if (predicate != null) {
            cq.where(predicate);
        }
        cq.groupBy(tagJoin);
        for (Object[] row : entityManager.createQuery(cq).getResultList()) {
            String tag = (String) row[0];
            long count = ((Number) row[1]).longValue();
            totals.merge(tag, count, Long::sum);
        }
    }

    private SystemCounters systemCounters() {
        SmtpStatus smtp = smtpHealthMonitor.currentStatus();
        SmtpWarning warning = smtp != null && smtp.failed() ? new SmtpWarning(smtp.lastCheckedAt(), smtp.message()) : null;
        return new SystemCounters(
                userRepository.countByRole(UserRole.PENDING),
                userRepository.countByRole(UserRole.EMAIL_VERIFICATION),
                notificationService.countUnacknowledged(),
                warning
        );
    }

    static int completionPercent(long completed, long total) {
        if (total <= 0) {
            return 0;
        }
        return (int) Math.round(completed * 100.0 / total);
    }

    /**
     * @param recruitAttribute the record's Recruit: {@code assignee} for tasks, {@code owner} otherwise.
     *                         Task drafts are private to their creator.
     */
    static <T extends ScopedDiaryEntry> Specification<T> scope(
            AuthenticatedUser currentUser,
            UUID recruitId,
            UUID departmentId,
            Enum<?> privateStatus,
            String recruitAttribute
    ) {
        return (root, cq, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            switch (currentUser.role()) {
                case RECRUIT -> {
                    predicates.add(cb.equal(root.get(recruitAttribute).get("id"), currentUser.id()));
                    if ("assignee".equals(recruitAttribute)) {
                        predicates.add(cb.or(
                                cb.notEqual(root.get("status"), privateStatus),
                                cb.equal(root.get("creator").get("id"), currentUser.id())
                        ));
                    }
                }
                case MANAGER -> {
                    predicates.add(cb.notEqual(root.get("status"), privateStatus));
                    predicates.add(cb.equal(root.get("manager").get("id"), currentUser.id()));
                }
                case ADMIN -> predicates.add(cb.notEqual(root.get("status"), privateStatus));
                default -> predicates.add(cb.disjunction());
            }
            if (recruitId != null) {
                predicates.add(cb.equal(root.get(recruitAttribute).get("id"), recruitId));
            }
            if (departmentId != null) {
                predicates.add(cb.equal(root.get("department").get("id"), departmentId));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    private static <T> Specification<T> statusNot(Enum<?> status) {
        return (root, cq, cb) -> cb.notEqual(root.get("status"), status);
    }

    private <T, E extends Enum<E>> Map<E, Long> countGrouped(
            Class<T> entityClass,
            Specification<T> spec,
            String field,
            Class<E> enumClass
    ) {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<Object[]> cq = cb.createQuery(Object[].class);
        Root<T> root = cq.from(entityClass);
        Predicate predicate = spec.toPredicate(root, cq, cb);
        cq.multiselect(root.get(field), cb.count(root));
        if (predicate != null) {
            cq.where(predicate);
        }
        cq.groupBy(root.get(field));

        Map<E, Long> counts = new EnumMap<>(enumClass);
        for (E value : enumClass.getEnumConstants()) {
            counts.put(value, 0L);
        }
        for (Object[] row : entityManager.createQuery(cq).getResultList()) {
            counts.put(enumClass.cast(row[0]), ((Number) row[1]).longValue());
        }
        return counts;
    }

    private static <E extends Enum<E>> long sum(Map<E, Long> counts) {
        return counts.values().stream().mapToLong(Long::longValue).sum();
    }

    private static <E extends Enum<E>> Map<String, Long> toLabelMap(Map<E, Long> counts) {
        return counts.entrySet().stream().collect(Collectors.toMap(
                e -> e.getKey().name(),
                Map.Entry::getValue,
                (a, b) -> a,
                LinkedHashMap::new
        ));
    }

    private static RecentEntry toRecent(String type, ScopedDiaryEntry entry, User recruit, String title, String status) {
        return new RecentEntry(
                type,
                entry.getId(),
                title,
                status,
                entry.getEntryDate(),
                recruit.getId(),
                recruit.getName(),
                entry.getUpdatedAt()
        );
    }
}
