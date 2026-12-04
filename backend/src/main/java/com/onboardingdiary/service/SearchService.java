package com.onboardingdiary.service;

import com.onboardingdiary.domain.AdditionalNote;
import com.onboardingdiary.domain.Feedback;
import com.onboardingdiary.domain.FeedbackStatus;
import com.onboardingdiary.domain.Issue;
import com.onboardingdiary.domain.IssueStatus;
import com.onboardingdiary.domain.NoteStatus;
import com.onboardingdiary.domain.TagMatchMode;
import com.onboardingdiary.domain.Task;
import com.onboardingdiary.domain.TaskStatus;
import com.onboardingdiary.domain.UserRole;
import com.onboardingdiary.dto.SearchResponse;
import com.onboardingdiary.dto.SearchResponse.SearchCounts;
import com.onboardingdiary.dto.SearchResponse.SearchGroup;
import com.onboardingdiary.dto.SearchResponse.SearchHit;
import com.onboardingdiary.exception.BadRequestException;
import com.onboardingdiary.exception.ForbiddenException;
import com.onboardingdiary.repository.AdditionalNoteRepository;
import com.onboardingdiary.repository.FeedbackRepository;
import com.onboardingdiary.repository.IssueRepository;
import com.onboardingdiary.repository.TaskRepository;
import com.onboardingdiary.security.AuthenticatedUser;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class SearchService {

    static final int MIN_QUERY_LENGTH = 2;
    static final int DEFAULT_PAGE_SIZE = 20;
    static final int MAX_PAGE_SIZE = 100;

    private static final Set<String> VALID_TYPES = Set.of("ALL", "TASK", "ISSUE", "FEEDBACK", "NOTE");
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("entryDate"), Sort.Order.desc("createdAt"));

    private final TaskRepository taskRepository;
    private final IssueRepository issueRepository;
    private final FeedbackRepository feedbackRepository;
    private final AdditionalNoteRepository noteRepository;
    private final RecruitLookupService recruitLookupService;

    @Transactional(readOnly = true)
    public SearchResponse search(
            AuthenticatedUser currentUser,
            String rawQuery,
            String rawType,
            List<String> rawTags,
            TagMatchMode tagMatchMode,
            UUID recruitId,
            UUID departmentId,
            int page,
            int size
    ) {
        UserRole role = currentUser.role();
        if (role == UserRole.RECRUIT) {
            recruitId = null;
            departmentId = null;
        } else if (role == UserRole.MANAGER) {
            departmentId = null;
            recruitLookupService.assertRecruitInScope(
                    currentUser, recruitId, "You can only search records for recruits you manage."
            );
        } else if (role != UserRole.ADMIN) {
            throw new ForbiddenException("FORBIDDEN", "You do not have access to search.");
        }

        String trimmedQuery = rawQuery == null
                ? ""
                : rawQuery.replaceAll("[\\s\\p{Zs}]+", " ").trim();
        if (rawQuery != null && !rawQuery.isEmpty() && trimmedQuery.length() < MIN_QUERY_LENGTH) {
            throw new BadRequestException("SEARCH_QUERY_TOO_SHORT", "Enter at least 2 characters to search.");
        }

        String normalizedType = rawType == null || rawType.isBlank()
                ? "ALL"
                : rawType.trim().toUpperCase(Locale.ROOT);
        if (!VALID_TYPES.contains(normalizedType)) {
            throw new BadRequestException("INVALID_SEARCH_TYPE", "Type must be ALL, TASK, ISSUE, FEEDBACK, or NOTE.");
        }

        List<String> filterTags = TagNormalizer.normalizeFilter(rawTags);
        TagMatchMode effectiveMatch = tagMatchMode == null ? TagMatchMode.ANY : tagMatchMode;
        int safePage = Math.max(page, 0);
        int safeSize = size <= 0 ? DEFAULT_PAGE_SIZE : Math.min(size, MAX_PAGE_SIZE);

        if (trimmedQuery.isEmpty() && filterTags.isEmpty()) {
            SearchGroup empty = SearchGroup.empty(0, safePage, safeSize);
            return new SearchResponse(
                    "", normalizedType, filterTags, effectiveMatch.name(),
                    SearchCounts.of(0, 0, 0, 0),
                    empty, empty, empty, empty
            );
        }

        List<String> words = trimmedQuery.isEmpty()
                ? List.of()
                : Arrays.stream(trimmedQuery.split(" "))
                        .filter(w -> !w.isEmpty())
                        .toList();

        Specification<Task> taskSpec = DashboardService
                .<Task>scope(currentUser, recruitId, departmentId, TaskStatus.DRAFT, "assignee")
                .and((root, cq, cb) -> TagSpecifications.hasTags(root, cq, cb, filterTags, effectiveMatch))
                .and(matchesWords(Task.class, words, List.of("title", "description"), true));

        Specification<Issue> issueSpec = DashboardService
                .<Issue>scope(currentUser, recruitId, departmentId, IssueStatus.DRAFT, "owner")
                .and((root, cq, cb) -> TagSpecifications.hasTags(root, cq, cb, filterTags, effectiveMatch))
                .and(matchesWords(Issue.class, words, List.of("title", "description", "resolutionNotes"), true));

        Specification<AdditionalNote> noteSpec = DashboardService
                .<AdditionalNote>scope(currentUser, recruitId, departmentId, NoteStatus.PRIVATE, "owner")
                .and((root, cq, cb) -> TagSpecifications.hasTags(root, cq, cb, filterTags, effectiveMatch))
                .and(matchesWords(AdditionalNote.class, words, List.of("title", "content"), true));

        boolean feedbackEligible = filterTags.isEmpty();
        Specification<Feedback> feedbackSpec = feedbackEligible
                ? DashboardService
                        .<Feedback>scope(currentUser, recruitId, departmentId, FeedbackStatus.DRAFT, "owner")
                        .and(matchesWords(Feedback.class, words, List.of("subject", "details"), false))
                : null;

        Pageable pageable = PageRequest.of(safePage, safeSize, NEWEST_FIRST);

        SearchGroup tasksGroup;
        long taskCount;
        if ("ALL".equals(normalizedType) || "TASK".equals(normalizedType)) {
            Page<Task> taskPage = taskRepository.findAll(taskSpec, pageable);
            taskCount = taskPage.getTotalElements();
            tasksGroup = toGroup(taskPage, t -> new SearchHit(
                    t.getId(), "TASK", t.getTitle(), t.getStatus().name(),
                    t.getEntryDate(), t.getAssignee().getId(), t.getAssignee().getName(),
                    sortedTags(t.getTags())
            ));
        } else {
            taskCount = taskRepository.count(taskSpec);
            tasksGroup = SearchGroup.empty(taskCount, safePage, safeSize);
        }

        SearchGroup issuesGroup;
        long issueCount;
        if ("ALL".equals(normalizedType) || "ISSUE".equals(normalizedType)) {
            Page<Issue> issuePage = issueRepository.findAll(issueSpec, pageable);
            issueCount = issuePage.getTotalElements();
            issuesGroup = toGroup(issuePage, i -> new SearchHit(
                    i.getId(), "ISSUE", i.getTitle(), i.getStatus().name(),
                    i.getEntryDate(), i.getOwner().getId(), i.getOwner().getName(),
                    sortedTags(i.getTags())
            ));
        } else {
            issueCount = issueRepository.count(issueSpec);
            issuesGroup = SearchGroup.empty(issueCount, safePage, safeSize);
        }

        SearchGroup feedbackGroup;
        long feedbackCount;
        if (!feedbackEligible) {
            feedbackCount = 0;
            feedbackGroup = SearchGroup.empty(0, safePage, safeSize);
        } else if ("ALL".equals(normalizedType) || "FEEDBACK".equals(normalizedType)) {
            Page<Feedback> feedbackPage = feedbackRepository.findAll(feedbackSpec, pageable);
            feedbackCount = feedbackPage.getTotalElements();
            feedbackGroup = toGroup(feedbackPage, f -> new SearchHit(
                    f.getId(), "FEEDBACK", f.getSubject(), f.getStatus().name(),
                    f.getEntryDate(), f.getOwner().getId(), f.getOwner().getName(),
                    List.of()
            ));
        } else {
            feedbackCount = feedbackRepository.count(feedbackSpec);
            feedbackGroup = SearchGroup.empty(feedbackCount, safePage, safeSize);
        }

        SearchGroup notesGroup;
        long noteCount;
        if ("ALL".equals(normalizedType) || "NOTE".equals(normalizedType)) {
            Page<AdditionalNote> notePage = noteRepository.findAll(noteSpec, pageable);
            noteCount = notePage.getTotalElements();
            notesGroup = toGroup(notePage, n -> new SearchHit(
                    n.getId(), "NOTE", n.getTitle(), n.getStatus().name(),
                    n.getEntryDate(), n.getOwner().getId(), n.getOwner().getName(),
                    sortedTags(n.getTags())
            ));
        } else {
            noteCount = noteRepository.count(noteSpec);
            notesGroup = SearchGroup.empty(noteCount, safePage, safeSize);
        }

        return new SearchResponse(
                trimmedQuery,
                normalizedType,
                filterTags,
                effectiveMatch.name(),
                SearchCounts.of(taskCount, issueCount, feedbackCount, noteCount),
                tasksGroup,
                issuesGroup,
                feedbackGroup,
                notesGroup
        );
    }

    private static <T> Specification<T> matchesWords(
            Class<T> entityClass,
            List<String> words,
            List<String> textFields,
            boolean searchTags
    ) {
        if (words.isEmpty()) {
            return (root, cq, cb) -> cb.conjunction();
        }
        return (root, cq, cb) -> {
            List<Predicate> wordPredicates = new ArrayList<>(words.size());
            for (String word : words) {
                String pattern = "%" + TagNormalizer.escapeLike(word.toLowerCase(Locale.ROOT)) + "%";
                List<Predicate> fieldMatches = new ArrayList<>(textFields.size() + (searchTags ? 1 : 0));
                for (String field : textFields) {
                    Expression<String> expr = root.get(field);
                    fieldMatches.add(cb.like(cb.lower(expr), pattern, '\\'));
                }
                if (searchTags) {
                    Subquery<Integer> sub = cq.subquery(Integer.class);
                    Root<T> subRoot = sub.from(entityClass);
                    Join<T, String> tagJoin = subRoot.join("tags");
                    sub.select(cb.literal(1)).where(cb.and(
                            cb.equal(subRoot.get("id"), root.get("id")),
                            cb.like(cb.lower(tagJoin), pattern, '\\')
                    ));
                    fieldMatches.add(cb.exists(sub));
                }
                wordPredicates.add(cb.or(fieldMatches.toArray(new Predicate[0])));
            }
            return cb.and(wordPredicates.toArray(new Predicate[0]));
        };
    }

    private static <T> SearchGroup toGroup(Page<T> page, java.util.function.Function<T, SearchHit> mapper) {
        List<SearchHit> items = page.getContent().stream().map(mapper).toList();
        return new SearchGroup(items, page.getTotalElements(), page.getTotalPages(), page.getNumber(), page.getSize());
    }

    private static List<String> sortedTags(Set<String> tags) {
        if (tags == null || tags.isEmpty()) {
            return List.of();
        }
        return tags.stream().sorted().toList();
    }
}
