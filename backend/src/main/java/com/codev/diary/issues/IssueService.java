package com.codev.diary.issues;

import com.codev.diary.common.ConflictException;
import com.codev.diary.common.InvalidRequestException;
import com.codev.diary.common.InvalidTransitionException;
import com.codev.diary.common.PageResponse;
import com.codev.diary.common.ResourceNotFoundException;
import com.codev.diary.security.AccessScope;
import com.codev.diary.security.AccessScopeService;
import com.codev.diary.security.AuthenticatedUser;
import com.codev.diary.users.User;
import com.codev.diary.users.UserRepository;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class IssueService {

    private static final String ISSUE_RESOURCE = "Issue";
    private static final String COMMENT_RESOURCE = "IssueComment";
    private static final Set<String> ALLOWED_ISSUE_SORTS = Set.of(
            "id",
            "reporterId",
            "assigneeId",
            "taskId",
            "title",
            "priority",
            "status",
            "resolvedAt",
            "createdAt",
            "updatedAt");
    private static final Set<String> ALLOWED_COMMENT_SORTS = Set.of("id", "authorId", "createdAt", "updatedAt");

    private final IssueRepository issueRepository;
    private final IssueCommentRepository commentRepository;
    private final UserRepository userRepository;
    private final AccessScopeService accessScopeService;

    public IssueService(
            IssueRepository issueRepository,
            IssueCommentRepository commentRepository,
            UserRepository userRepository,
            AccessScopeService accessScopeService) {
        this.issueRepository = issueRepository;
        this.commentRepository = commentRepository;
        this.userRepository = userRepository;
        this.accessScopeService = accessScopeService;
    }

    @Transactional(readOnly = true)
    public PageResponse<IssueDto> list(
            AuthenticatedUser caller,
            IssueStatus status,
            IssuePriority priority,
            Long reporterId,
            Pageable pageable) {
        validateSort(pageable.getSort(), ALLOWED_ISSUE_SORTS);
        AccessScope scope = accessScopeService.scopeFor(caller);
        Page<Issue> page = issueRepository.findAll(
                IssueSpecifications.matching(scope, status, priority, reporterId), pageable);
        Map<Long, String> names = loadUserNamesForIssues(page.getContent());
        return PageResponse.from(page, issue -> toIssueDto(issue, names));
    }

    @Transactional
    public IssueDto create(AuthenticatedUser caller, CreateIssueRequest request) {
        Issue issue = new Issue(
                caller.id(),
                caller.managerId(),
                request.taskId(),
                request.title().trim(),
                request.description().trim(),
                request.priority());
        Issue saved = issueRepository.saveAndFlush(issue);
        Map<Long, String> names = loadUserNamesForIssues(Set.of(saved));
        return toIssueDto(saved, names);
    }

    @Transactional(readOnly = true)
    public IssueDto get(AuthenticatedUser caller, Long issueId) {
        Issue issue = loadInScope(caller, issueId);
        Map<Long, String> names = loadUserNamesForIssues(Set.of(issue));
        return toIssueDto(issue, names);
    }

    @Transactional
    public IssueDto update(AuthenticatedUser caller, Long issueId, UpdateIssueRequest request) {
        Issue issue = loadInScope(caller, issueId);
        if (caller.isRecruit() && issue.getStatus() != IssueStatus.OPEN) {
            throw new ConflictException("Issues can only be edited by the reporter while OPEN.");
        }
        issue.setTitle(request.title().trim());
        issue.setDescription(request.description().trim());
        if (request.priority() != null) {
            issue.setPriority(request.priority());
        }
        issue.setTaskId(request.taskId());
        Issue saved = issueRepository.saveAndFlush(issue);
        Map<Long, String> names = loadUserNamesForIssues(Set.of(saved));
        return toIssueDto(saved, names);
    }

    @Transactional
    public IssueDto updateStatus(AuthenticatedUser caller, Long issueId, UpdateIssueStatusRequest request) {
        Issue issue = loadInScope(caller, issueId);
        IssueStatus current = issue.getStatus();
        IssueStatus target = request.status();

        if (!current.canTransitionTo(target)) {
            throw InvalidTransitionException.of(current, target);
        }
        if (caller.isRecruit() && current != IssueStatus.RESOLVED) {
            throw new AccessDeniedException("Recruits may only close or reopen RESOLVED issues.");
        }

        issue.setStatus(target);
        if (target == IssueStatus.RESOLVED) {
            issue.setResolvedAt(Instant.now());
        } else if (target == IssueStatus.OPEN) {
            issue.setResolvedAt(null);
        }
        Issue saved = issueRepository.saveAndFlush(issue);
        Map<Long, String> names = loadUserNamesForIssues(Set.of(saved));
        return toIssueDto(saved, names);
    }

    @Transactional
    public void delete(Long issueId) {
        Issue issue = issueRepository
                .findById(issueId)
                .orElseThrow(() -> ResourceNotFoundException.of(ISSUE_RESOURCE, issueId));
        issueRepository.delete(issue);
    }

    @Transactional(readOnly = true)
    public PageResponse<IssueCommentDto> listComments(AuthenticatedUser caller, Long issueId, Pageable pageable) {
        validateSort(pageable.getSort(), ALLOWED_COMMENT_SORTS);
        loadInScope(caller, issueId);
        Page<IssueComment> page = commentRepository.findByIssueId(issueId, pageable);
        Map<Long, String> names = loadUserNamesForComments(page.getContent());
        return PageResponse.from(page, comment -> toCommentDto(comment, names));
    }

    @Transactional
    public IssueCommentDto createComment(
            AuthenticatedUser caller, Long issueId, CreateIssueCommentRequest request) {
        loadInScope(caller, issueId);
        IssueComment comment = new IssueComment(issueId, caller.id(), request.body().trim());
        IssueComment saved = commentRepository.saveAndFlush(comment);
        Map<Long, String> names = loadUserNamesForComments(Set.of(saved));
        return toCommentDto(saved, names);
    }

    @Transactional
    public IssueCommentDto updateComment(
            AuthenticatedUser caller, Long issueId, Long commentId, UpdateIssueCommentRequest request) {
        loadInScope(caller, issueId);
        IssueComment comment = loadComment(issueId, commentId);
        if (!comment.getAuthorId().equals(caller.id())) {
            throw new AccessDeniedException("Only the comment author may edit this comment.");
        }
        comment.setBody(request.body().trim());
        IssueComment saved = commentRepository.saveAndFlush(comment);
        Map<Long, String> names = loadUserNamesForComments(Set.of(saved));
        return toCommentDto(saved, names);
    }

    @Transactional
    public void deleteComment(AuthenticatedUser caller, Long issueId, Long commentId) {
        loadInScope(caller, issueId);
        IssueComment comment = loadComment(issueId, commentId);
        if (!caller.isAdmin() && !comment.getAuthorId().equals(caller.id())) {
            throw new AccessDeniedException("Only the comment author or an admin may delete this comment.");
        }
        commentRepository.delete(comment);
    }

    private static void validateSort(Sort sort, Set<String> allowed) {
        for (Sort.Order order : sort) {
            if (!allowed.contains(order.getProperty())) {
                throw new InvalidRequestException("Unsupported sort field: " + order.getProperty());
            }
        }
    }

    private Issue loadInScope(AuthenticatedUser caller, Long issueId) {
        Issue issue = issueRepository
                .findById(issueId)
                .orElseThrow(() -> ResourceNotFoundException.of(ISSUE_RESOURCE, issueId));
        return accessScopeService.requireInScope(caller, issue, Issue::getReporterId, ISSUE_RESOURCE, issueId);
    }

    private IssueComment loadComment(Long issueId, Long commentId) {
        return commentRepository
                .findByIdAndIssueId(commentId, issueId)
                .orElseThrow(() -> ResourceNotFoundException.of(COMMENT_RESOURCE, commentId));
    }

    private Map<Long, String> loadUserNamesForIssues(Collection<Issue> issues) {
        Set<Long> userIds = new HashSet<>();
        for (Issue issue : issues) {
            userIds.add(issue.getReporterId());
            if (issue.getAssigneeId() != null) {
                userIds.add(issue.getAssigneeId());
            }
        }
        return loadUserNames(userIds);
    }

    private Map<Long, String> loadUserNamesForComments(Collection<IssueComment> comments) {
        Set<Long> userIds = new HashSet<>();
        for (IssueComment comment : comments) {
            userIds.add(comment.getAuthorId());
        }
        return loadUserNames(userIds);
    }

    private Map<Long, String> loadUserNames(Set<Long> userIds) {
        if (userIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> names = new HashMap<>();
        for (User user : userRepository.findAllById(userIds)) {
            names.put(user.getId(), user.getFullName());
        }
        return names;
    }

    private IssueDto toIssueDto(Issue issue, Map<Long, String> names) {
        return new IssueDto(
                issue.getId(),
                issue.getReporterId(),
                names.getOrDefault(issue.getReporterId(), ""),
                issue.getAssigneeId(),
                issue.getAssigneeId() != null ? names.get(issue.getAssigneeId()) : null,
                issue.getTaskId(),
                issue.getTitle(),
                issue.getDescription(),
                issue.getPriority(),
                issue.getStatus(),
                issue.getResolvedAt(),
                issue.getCreatedAt(),
                issue.getUpdatedAt());
    }

    private IssueCommentDto toCommentDto(IssueComment comment, Map<Long, String> names) {
        return new IssueCommentDto(
                comment.getId(),
                comment.getIssueId(),
                comment.getAuthorId(),
                names.getOrDefault(comment.getAuthorId(), ""),
                comment.getBody(),
                comment.getCreatedAt(),
                comment.getUpdatedAt());
    }
}
