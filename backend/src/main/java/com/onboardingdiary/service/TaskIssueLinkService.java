package com.onboardingdiary.service;

import com.onboardingdiary.domain.DiaryEntityType;
import com.onboardingdiary.domain.Issue;
import com.onboardingdiary.domain.IssueStatus;
import com.onboardingdiary.domain.Task;
import com.onboardingdiary.domain.TaskIssueLink;
import com.onboardingdiary.domain.User;
import com.onboardingdiary.dto.CreateIssueRequest;
import com.onboardingdiary.dto.LinkIssueRequest;
import com.onboardingdiary.dto.LinkTaskRequest;
import com.onboardingdiary.dto.LinkedRecordResponse;
import com.onboardingdiary.exception.BadRequestException;
import com.onboardingdiary.exception.ConflictException;
import com.onboardingdiary.exception.ForbiddenException;
import com.onboardingdiary.exception.NotFoundException;
import com.onboardingdiary.repository.IssueRepository;
import com.onboardingdiary.repository.TaskIssueLinkRepository;
import com.onboardingdiary.repository.TaskRepository;
import com.onboardingdiary.repository.UserRepository;
import com.onboardingdiary.security.AuthenticatedUser;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Task ↔ Issue links (US-59). Task-side and issue-side endpoints both go through
 * {@link #link} / {@link #unlink}, so the rules and blocking effect are identical.
 */
@Service
@RequiredArgsConstructor
public class TaskIssueLinkService {

    private final TaskRepository taskRepository;
    private final IssueRepository issueRepository;
    private final UserRepository userRepository;
    private final TaskIssueLinkRepository linkRepository;
    private final TaskBlockingService blockingService;
    private final TaskPermissionPolicy taskPolicy;
    private final TaskService taskService;
    private final IssueService issueService;
    private final Clock clock;
    private final AuditRecorder auditRecorder;

    @Transactional(readOnly = true)
    public List<LinkedRecordResponse> issuesOfTask(AuthenticatedUser user, UUID taskId) {
        visibleTask(user, taskId);
        return linkRepository.findByTaskId(taskId).stream()
                .filter(link -> issueService.canView(user, link.getIssue()))
                .map(link -> {
                    Issue issue = link.getIssue();
                    return new LinkedRecordResponse(issue.getId(), issue.getTitle(), issue.getStatus().name(),
                            issue.getEntryDate(), link.getCreatedAt());
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public List<LinkedRecordResponse> tasksOfIssue(AuthenticatedUser user, UUID issueId) {
        visibleIssue(user, issueId);
        return linkRepository.findByIssueId(issueId).stream()
                .filter(link -> taskPolicy.canView(user, link.getTask()))
                .map(link -> {
                    Task task = link.getTask();
                    return new LinkedRecordResponse(task.getId(), task.getTitle(), task.getStatus().name(),
                            task.getEntryDate(), link.getCreatedAt());
                })
                .toList();
    }

    /** {@code POST /api/tasks/{id}/links}. Returns the task id. */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public UUID linkFromTask(AuthenticatedUser user, UUID taskId, LinkIssueRequest request) {
        if (exactlyOne(request.issueId(), request.newIssue(), "issueId", "newIssue")) {
            link(user, taskId, request.issueId(), Side.TASK, request.version());
        } else {
            Task task = linkableTask(user, taskId);
            checkVersion(request.version(), task.getVersion(), "task");
            UUID issueId = issueService.createIssue(user, openIssue(request.newIssue())).id();
            link(user, taskId, issueId, Side.TASK, request.version());
        }
        return taskId;
    }

    /** {@code POST /api/issues/{id}/links}. Returns the issue id. */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public UUID linkFromIssue(AuthenticatedUser user, UUID issueId, LinkTaskRequest request) {
        if (exactlyOne(request.taskId(), request.newTask(), "taskId", "newTask")) {
            link(user, request.taskId(), issueId, Side.ISSUE, request.version());
        } else {
            Issue issue = linkableIssue(user, issueId);
            checkVersion(request.version(), issue.getVersion(), "issue");
            UUID taskId = taskService.createTask(user, request.newTask()).id();
            link(user, taskId, issueId, Side.ISSUE, request.version());
        }
        return issueId;
    }

    /** {@code DELETE /api/tasks/{id}/links/{issueId}} (version = task version). */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public void unlinkFromTask(AuthenticatedUser user, UUID taskId, UUID issueId, Long version) {
        unlink(user, taskId, issueId, Side.TASK, version);
    }

    /** {@code DELETE /api/issues/{id}/links/{taskId}} (version = issue version). */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public void unlinkFromIssue(AuthenticatedUser user, UUID issueId, UUID taskId, Long version) {
        unlink(user, taskId, issueId, Side.ISSUE, version);
    }

    /** The page the request came from: its record is the one whose scope and version are checked first. */
    private enum Side { TASK, ISSUE }

    private record Locked(Task task, Issue issue) {}

    /**
     * Scope is checked on unlocked reads first, so a request for another recruit's records never locks them.
     * Then ADR-29 lock order: issue first, then task, and the checks are repeated on the locked rows.
     * Callers run in READ COMMITTED so the blocking recompute sees issues resolved by concurrent requests.
     */
    private Locked lockPair(AuthenticatedUser user, UUID taskId, UUID issueId, Side side, Long version) {
        if (side == Side.TASK) {
            checkVersion(version, linkableTask(user, taskId).getVersion(), "task");
            requireVisible(user, issueRepository.findWithRelationsById(issueId));
        } else {
            checkVersion(version, linkableIssue(user, issueId).getVersion(), "issue");
            linkableTask(user, taskId);
        }
        Optional<Issue> issue = issueRepository.findByIdForUpdate(issueId);
        Optional<Task> task = taskRepository.findAllByIdForUpdate(List.of(taskId)).stream().findFirst();
        if (side == Side.TASK) {
            Task t = requireLinkable(user, task);
            checkVersion(version, t.getVersion(), "task");
            return new Locked(t, requireVisible(user, issue));
        }
        Issue i = requireLinkableIssue(user, issue);
        checkVersion(version, i.getVersion(), "issue");
        return new Locked(requireLinkable(user, task), i);
    }

    private void link(AuthenticatedUser user, UUID taskId, UUID issueId, Side side, Long version) {
        Locked locked = lockPair(user, taskId, issueId, side, version);
        Task task = locked.task();
        Issue issue = locked.issue();
        if (issue.getStatus() == IssueStatus.DRAFT) {
            throw new BadRequestException("ISSUE_DRAFT_NOT_LINKABLE",
                    "Draft issues cannot be linked. Submit the issue first.");
        }
        if (!issue.getOwner().getId().equals(task.getAssignee().getId())) {
            throw new BadRequestException("LINK_RECRUIT_MISMATCH",
                    "The task and the issue must belong to the same recruit.");
        }
        if (issue.getStatus().isTerminal() || task.getStatus().isTerminal()) {
            throw new ConflictException("LINK_TARGET_CLOSED",
                    "Links can only be added between an unresolved issue and a task that is not completed.");
        }
        TaskIssueLink.Key key = new TaskIssueLink.Key(taskId, issueId);
        if (linkRepository.existsById(key)) {
            throw new ConflictException("LINK_ALREADY_EXISTS", "This task and issue are already linked.");
        }
        User actor = userRepository.getReferenceById(user.id());
        linkRepository.saveAndFlush(new TaskIssueLink(task, issue, actor, clock.instant()));
        recordLink(user, task, issue, true);
        blockingService.recompute(task, user.id());
        taskRepository.flush();
    }

    private void unlink(AuthenticatedUser user, UUID taskId, UUID issueId, Side side, Long version) {
        Locked locked = lockPair(user, taskId, issueId, side, version);
        Task task = locked.task();
        Issue issue = locked.issue();
        TaskIssueLink link = linkRepository.findById(new TaskIssueLink.Key(taskId, issueId))
                .orElseThrow(() -> new NotFoundException("LINK_NOT_FOUND", "This task and issue are not linked."));
        if (issue.getStatus().isTerminal() || task.getStatus().isTerminal()) {
            throw new ConflictException("LINK_TARGET_CLOSED",
                    "Links on a resolved issue or a completed task cannot be removed.");
        }
        linkRepository.delete(link);
        linkRepository.flush();
        recordLink(user, task, issue, false);
        blockingService.recompute(task, user.id());
        taskRepository.flush();
    }

    /** Both records get a history row; a draft task's title stays private to its creator on the issue side too. */
    private void recordLink(AuthenticatedUser user, Task task, Issue issue, boolean linked) {
        boolean draft = !task.getStatus().isPublished();
        auditRecorder.record(DiaryEntityType.TASK, task.getId(), user.id(), draft, AuditRecorder.LINKED_ISSUE,
                linked ? null : issue.getTitle(), linked ? issue.getTitle() : null);
        auditRecorder.record(DiaryEntityType.ISSUE, issue.getId(), user.id(), draft, AuditRecorder.LINKED_TASK,
                linked ? null : task.getTitle(), linked ? task.getTitle() : null);
    }

    private Task requireLinkable(AuthenticatedUser user, Optional<Task> task) {
        Task found = task.filter(t -> taskPolicy.canView(user, t))
                .orElseThrow(() -> new NotFoundException("TASK_NOT_FOUND", "Task not found."));
        if (!taskPolicy.canLink(user, found)) {
            throw new ForbiddenException("LINK_NOT_ALLOWED", "Only the assigned recruit can change links.");
        }
        return found;
    }

    private Issue requireVisible(AuthenticatedUser user, Optional<Issue> issue) {
        return issue.filter(i -> issueService.canView(user, i))
                .orElseThrow(() -> new NotFoundException("ISSUE_NOT_FOUND", "Issue not found."));
    }

    private Issue requireLinkableIssue(AuthenticatedUser user, Optional<Issue> issue) {
        Issue found = requireVisible(user, issue);
        if (!found.getOwner().getId().equals(user.id())) {
            throw new ForbiddenException("LINK_NOT_ALLOWED", "Only the recruit who reported the issue can change links.");
        }
        return found;
    }

    private Task visibleTask(AuthenticatedUser user, UUID taskId) {
        return taskRepository.findWithRelationsById(taskId)
                .filter(task -> taskPolicy.canView(user, task))
                .orElseThrow(() -> new NotFoundException("TASK_NOT_FOUND", "Task not found."));
    }

    private Issue visibleIssue(AuthenticatedUser user, UUID issueId) {
        return issueRepository.findWithRelationsById(issueId)
                .filter(issue -> issueService.canView(user, issue))
                .orElseThrow(() -> new NotFoundException("ISSUE_NOT_FOUND", "Issue not found."));
    }

    private Task linkableTask(AuthenticatedUser user, UUID taskId) {
        return requireLinkable(user, taskRepository.findWithRelationsById(taskId));
    }

    private Issue linkableIssue(AuthenticatedUser user, UUID issueId) {
        return requireLinkableIssue(user, issueRepository.findWithRelationsById(issueId));
    }

    private static CreateIssueRequest openIssue(CreateIssueRequest request) {
        if (request.initialStatus() != null && request.initialStatus() != IssueStatus.OPEN) {
            throw new BadRequestException("ISSUE_DRAFT_NOT_LINKABLE", "A new linked issue is created Open.");
        }
        return new CreateIssueRequest(request.entryDate(), request.title(), request.description(),
                request.severity(), IssueStatus.OPEN, request.tags());
    }

    /** True when the existing-record id is given, false when the new-record payload is given. */
    private static boolean exactlyOne(UUID existing, Object created, String existingName, String createdName) {
        if ((existing == null) == (created == null)) {
            throw new BadRequestException("INVALID_LINK_REQUEST",
                    "Provide exactly one of " + existingName + " or " + createdName + ".");
        }
        return existing != null;
    }

    private static void checkVersion(Long requested, Long current, String record) {
        if (requested == null || !requested.equals(current)) {
            throw new ConflictException("OPTIMISTIC_LOCK_CONFLICT",
                    "This " + record + " was modified by another session. Please reload and try again.");
        }
    }
}
