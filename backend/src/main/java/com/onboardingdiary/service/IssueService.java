package com.onboardingdiary.service;

import com.onboardingdiary.config.BusinessTime;
import com.onboardingdiary.domain.DiaryEntityType;
import com.onboardingdiary.domain.Issue;
import com.onboardingdiary.domain.IssueSeverity;
import com.onboardingdiary.domain.IssueStatus;
import com.onboardingdiary.domain.TagMatchMode;
import com.onboardingdiary.domain.User;
import com.onboardingdiary.domain.UserRole;
import com.onboardingdiary.dto.CreateIssueRequest;
import com.onboardingdiary.dto.IssueResponse;
import com.onboardingdiary.dto.PageResponse;
import com.onboardingdiary.dto.PaginationUtils;
import com.onboardingdiary.dto.UpdateIssueRequest;
import com.onboardingdiary.exception.BadRequestException;
import com.onboardingdiary.exception.ConflictException;
import com.onboardingdiary.exception.ForbiddenException;
import com.onboardingdiary.exception.NotFoundException;
import com.onboardingdiary.export.IssueCsvExporter;
import com.onboardingdiary.repository.IssueRepository;
import com.onboardingdiary.repository.UserRepository;
import com.onboardingdiary.security.AuthenticatedUser;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class IssueService {

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "entryDate", "createdAt", "updatedAt", "title", "status", "severity"
    );

    private static final Sort DEFAULT_SORT = Sort.by(
            Sort.Order.desc("entryDate"),
            Sort.Order.desc("createdAt")
    );

    private final IssueRepository issueRepository;
    private final UserRepository userRepository;
    private final IssueCsvExporter issueCsvExporter;
    private final TaskBlockingService blockingService;
    private final DiaryChildCleaner childCleaner;
    private final AuditRecorder auditRecorder;
    private final BusinessTime businessTime;

    @Transactional(readOnly = true)
    public PageResponse<IssueResponse> listIssues(
            AuthenticatedUser currentUser,
            List<IssueStatus> statuses,
            List<IssueSeverity> severities,
            LocalDate from,
            LocalDate to,
            UUID recruitId,
            UUID departmentId,
            String query,
            List<String> tags,
            TagMatchMode tagMatch,
            Pageable pageable
    ) {
        validateDateRange(from, to);
        Pageable sanitized = PaginationUtils.sanitize(pageable, ALLOWED_SORT_FIELDS, DEFAULT_SORT);
        Specification<Issue> spec = buildSpec(
                currentUser, statuses, severities, from, to, recruitId, departmentId, query, tags, tagMatch
        );
        Page<Issue> page = issueRepository.findAll(spec, sanitized);
        return PageResponse.from(page.map(this::toResponse));
    }

    @Transactional(readOnly = true)
    public List<IssueResponse> listAllIssues(
            AuthenticatedUser currentUser,
            List<IssueStatus> statuses,
            List<IssueSeverity> severities,
            LocalDate from,
            LocalDate to,
            UUID recruitId,
            UUID departmentId,
            String query,
            List<String> tags,
            TagMatchMode tagMatch
    ) {
        validateDateRange(from, to);
        Specification<Issue> spec = buildSpec(
                currentUser, statuses, severities, from, to, recruitId, departmentId, query, tags, tagMatch
        );
        return issueRepository.findAll(spec, DEFAULT_SORT)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public byte[] exportIssuesCsv(
            AuthenticatedUser currentUser,
            List<IssueStatus> statuses,
            List<IssueSeverity> severities,
            LocalDate from,
            LocalDate to,
            UUID recruitId,
            UUID departmentId,
            String query,
            List<String> tags,
            TagMatchMode tagMatch
    ) {
        List<IssueResponse> rows = listAllIssues(currentUser, statuses, severities, from, to, recruitId, departmentId, query, tags, tagMatch);
        boolean includeRecruitColumn = currentUser.role() != UserRole.RECRUIT;
        return issueCsvExporter.export(rows, includeRecruitColumn);
    }

    @Transactional(readOnly = true)
    public IssueResponse getIssue(AuthenticatedUser currentUser, UUID issueId) {
        Issue issue = issueRepository.findWithRelationsById(issueId)
                .orElseThrow(() -> new NotFoundException("ISSUE_NOT_FOUND", "Issue not found."));
        if (!canView(currentUser, issue)) {
            throw new NotFoundException("ISSUE_NOT_FOUND", "Issue not found.");
        }
        return toResponse(issue);
    }

    @Transactional(rollbackFor = Exception.class)
    public IssueResponse createIssue(AuthenticatedUser currentUser, CreateIssueRequest request) {
        if (currentUser.role() != UserRole.RECRUIT) {
            throw new ForbiddenException("RECRUIT_ONLY", "Only recruits can report onboarding issues.");
        }
        IssueStatus initialStatus = request.initialStatus() == null ? IssueStatus.DRAFT : request.initialStatus();
        if (initialStatus != IssueStatus.DRAFT && initialStatus != IssueStatus.OPEN) {
            throw new BadRequestException(
                    "INVALID_INITIAL_STATUS",
                    "New issues must start in Draft or Open status."
            );
        }

        User owner = userRepository.findWithRelationsById(currentUser.id())
                .orElseThrow(() -> new NotFoundException("USER_NOT_FOUND", "User account not found."));

        Issue issue = new Issue();
        issue.setOwner(owner);
        issue.setEntryDate(request.entryDate());
        issue.setTitle(request.title().trim());
        issue.setDescription(request.description().trim());
        issue.setSeverity(request.severity());
        issue.setTags(TagNormalizer.normalize(request.tags()));
        issue.setStatus(initialStatus);

        if (initialStatus.isPublished()) {
            issue.setDepartment(owner.getDepartment());
            issue.setManager(owner.getManager());
            issue.setPublishedAt(businessTime.now());
        }
        if (initialStatus == IssueStatus.RESOLVED) {
            issue.setResolvedAt(businessTime.now());
        }

        Issue saved = issueRepository.saveAndFlush(issue);
        auditRecorder.created(DiaryEntityType.ISSUE, saved.getId(), currentUser.id(),
                !initialStatus.isPublished(), saved.getTitle());
        return toResponse(saved);
    }

    // READ COMMITTED: the blocking recompute must see links and issues committed by concurrent requests.
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public IssueResponse updateIssue(AuthenticatedUser currentUser, UUID issueId, UpdateIssueRequest request) {
        if (currentUser.role() != UserRole.RECRUIT) {
            throw new ForbiddenException("RECRUIT_ONLY", "Only recruits can modify onboarding issues.");
        }
        // ADR-29: the issue is locked before any linked task.
        issueRepository.findByIdForUpdate(issueId);
        Issue issue = issueRepository.findWithRelationsById(issueId)
                .orElseThrow(() -> new NotFoundException("ISSUE_NOT_FOUND", "Issue not found."));
        if (!issue.getOwner().getId().equals(currentUser.id())) {
            throw new NotFoundException("ISSUE_NOT_FOUND", "Issue not found.");
        }
        if (issue.getStatus().isTerminal()) {
            throw new ConflictException(
                    "TERMINAL_STATE_IMMUTABLE",
                    "Resolved issues cannot be modified."
            );
        }
        if (request.version() == null || !request.version().equals(issue.getVersion())) {
            throw new ConflictException(
                    "OPTIMISTIC_LOCK_CONFLICT",
                    "This issue was modified by another session. Please reload and try again."
            );
        }
        Map<String, String> before = AuditRecorder.snapshot(issue);

        if (request.entryDate() != null) {
            issue.setEntryDate(request.entryDate());
        }
        if (request.title() != null) {
            String trimmed = request.title().trim();
            if (trimmed.isEmpty()) {
                throw new BadRequestException("INVALID_TITLE", "Issue title cannot be blank.");
            }
            issue.setTitle(trimmed);
        }
        if (request.description() != null) {
            String trimmed = request.description().trim();
            if (trimmed.isEmpty()) {
                throw new BadRequestException("INVALID_DESCRIPTION", "Issue description cannot be blank.");
            }
            issue.setDescription(trimmed);
        }
        if (request.severity() != null) {
            issue.setSeverity(request.severity());
        }
        if (request.resolutionNotes() != null) {
            String trimmed = request.resolutionNotes().trim();
            issue.setResolutionNotes(trimmed.isEmpty() ? null : trimmed);
        }
        if (request.tags() != null) {
            issue.setTags(TagNormalizer.normalize(request.tags()));
        }
        if (request.status() != null && request.status() != issue.getStatus()) {
            IssueStatus currentStatus = issue.getStatus();
            IssueStatus targetStatus = request.status();
            if (!currentStatus.canTransitionTo(targetStatus)) {
                throw new ConflictException(
                        "INVALID_STATE_TRANSITION",
                        "Cannot transition issue from " + formatStatus(currentStatus)
                                + " to " + formatStatus(targetStatus) + "."
                );
            }
            if (targetStatus == IssueStatus.RESOLVED
                    && (issue.getResolutionNotes() == null || issue.getResolutionNotes().isBlank())) {
                throw new BadRequestException(
                        "RESOLUTION_NOTES_REQUIRED",
                        "Resolution notes are required when resolving an issue."
                );
            }
            if (!currentStatus.isPublished() && targetStatus.isPublished()) {
                User owner = userRepository.findWithRelationsById(currentUser.id())
                        .orElseThrow(() -> new NotFoundException("USER_NOT_FOUND", "User account not found."));
                issue.setDepartment(owner.getDepartment());
                issue.setManager(owner.getManager());
                if (issue.getPublishedAt() == null) {
                    issue.setPublishedAt(businessTime.now());
                }
            }
            issue.setStatus(targetStatus);
            if (targetStatus == IssueStatus.RESOLVED) {
                issue.setResolvedAt(businessTime.now());
            } else {
                issue.setResolvedAt(null);
            }
        }

        Issue saved = issueRepository.saveAndFlush(issue);
        auditRecorder.changes(DiaryEntityType.ISSUE, saved.getId(), currentUser.id(),
                !saved.getStatus().isPublished(), before, AuditRecorder.snapshot(saved));
        if (saved.getStatus() == IssueStatus.RESOLVED) {
            blockingService.recomputeTasksOf(saved.getId(), currentUser.id());
        }
        return toResponse(saved);
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteIssue(AuthenticatedUser currentUser, UUID issueId) {
        if (currentUser.role() != UserRole.RECRUIT) {
            throw new ForbiddenException("RECRUIT_ONLY", "Only recruits can delete onboarding issues.");
        }
        Issue issue = issueRepository.findWithRelationsById(issueId)
                .orElseThrow(() -> new NotFoundException("ISSUE_NOT_FOUND", "Issue not found."));
        if (!issue.getOwner().getId().equals(currentUser.id())) {
            throw new NotFoundException("ISSUE_NOT_FOUND", "Issue not found.");
        }
        if (issue.getStatus() != IssueStatus.DRAFT) {
            throw new ConflictException(
                    "DELETE_NOT_ALLOWED",
                    "Only draft issues can be deleted."
            );
        }
        childCleaner.deleteChildren(DiaryEntityType.ISSUE, issueId);
        issueRepository.delete(issue);
        issueRepository.flush();
    }

    private Specification<Issue> buildSpec(
            AuthenticatedUser currentUser,
            List<IssueStatus> statuses,
            List<IssueSeverity> severities,
            LocalDate from,
            LocalDate to,
            UUID recruitId,
            UUID departmentId,
            String query,
            List<String> tags,
            TagMatchMode tagMatch
    ) {
        List<String> normalizedTags = TagNormalizer.normalizeFilter(tags);
        return (root, cq, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (currentUser.role() == UserRole.RECRUIT) {
                predicates.add(cb.equal(root.get("owner").get("id"), currentUser.id()));
            } else if (currentUser.role() == UserRole.MANAGER) {
                predicates.add(cb.notEqual(root.get("status"), IssueStatus.DRAFT));
                predicates.add(cb.equal(root.get("manager").get("id"), currentUser.id()));
            } else if (currentUser.role() == UserRole.ADMIN) {
                predicates.add(cb.notEqual(root.get("status"), IssueStatus.DRAFT));
            } else {
                predicates.add(cb.disjunction());
            }

            if (statuses != null && !statuses.isEmpty()) {
                predicates.add(root.get("status").in(statuses));
            }
            if (severities != null && !severities.isEmpty()) {
                predicates.add(root.get("severity").in(severities));
            }
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("entryDate"), from));
            }
            if (to != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("entryDate"), to));
            }
            if (!normalizedTags.isEmpty()) {
                predicates.add(TagSpecifications.hasTags(root, cq, cb, normalizedTags, tagMatch));
            }
            if (currentUser.role() != UserRole.RECRUIT) {
                if (recruitId != null) {
                    predicates.add(cb.equal(root.get("owner").get("id"), recruitId));
                }
                if (departmentId != null) {
                    predicates.add(cb.equal(root.get("department").get("id"), departmentId));
                }
            }
            if (query != null && !query.isBlank()) {
                String escaped = query.trim().toLowerCase(Locale.ROOT)
                        .replace("\\", "\\\\")
                        .replace("%", "\\%")
                        .replace("_", "\\_");
                String pattern = "%" + escaped + "%";
                if (currentUser.role() != UserRole.RECRUIT) {
                    Join<Issue, User> ownerJoin = root.join("owner", JoinType.LEFT);
                    predicates.add(cb.or(
                            cb.like(cb.lower(root.get("title")), pattern, '\\'),
                            cb.like(cb.lower(root.get("description")), pattern, '\\'),
                            cb.like(cb.lower(ownerJoin.get("name")), pattern, '\\'),
                            cb.like(cb.lower(ownerJoin.get("email")), pattern, '\\')
                    ));
                } else {
                    predicates.add(cb.or(
                            cb.like(cb.lower(root.get("title")), pattern, '\\'),
                            cb.like(cb.lower(root.get("description")), pattern, '\\')
                    ));
                }
            }

            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    boolean canView(AuthenticatedUser currentUser, Issue issue) {
        return switch (currentUser.role()) {
            case RECRUIT -> issue.getOwner().getId().equals(currentUser.id());
            case MANAGER -> issue.getStatus().isPublished()
                    && issue.getManager() != null
                    && issue.getManager().getId().equals(currentUser.id());
            case ADMIN -> issue.getStatus().isPublished();
            case PENDING, EMAIL_VERIFICATION -> false;
        };
    }

    private void validateDateRange(LocalDate from, LocalDate to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new BadRequestException(
                    "INVALID_DATE_RANGE",
                    "Start date cannot be after end date."
            );
        }
    }

    private String formatStatus(IssueStatus status) {
        return switch (status) {
            case DRAFT -> "Draft";
            case OPEN -> "Open";
            case IN_PROGRESS -> "In Progress";
            case RESOLVED -> "Resolved";
        };
    }

    private IssueResponse toResponse(Issue issue) {
        return new IssueResponse(
                issue.getId(),
                issue.getOwner().getId(),
                issue.getOwner().getName(),
                issue.getOwner().getEmail(),
                issue.getEntryDate(),
                issue.getTitle(),
                issue.getDescription(),
                issue.getSeverity(),
                issue.getStatus(),
                issue.getResolutionNotes(),
                issue.getDepartment() != null ? issue.getDepartment().getId() : null,
                issue.getDepartment() != null ? issue.getDepartment().getName() : null,
                issue.getManager() != null ? issue.getManager().getId() : null,
                issue.getManager() != null ? issue.getManager().getName() : null,
                issue.getVersion(),
                issue.getCreatedAt(),
                issue.getUpdatedAt(),
                issue.getTags() != null ? issue.getTags().stream().sorted().toList() : List.of()
        );
    }
}
