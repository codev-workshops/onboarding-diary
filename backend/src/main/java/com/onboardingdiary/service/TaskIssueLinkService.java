package com.onboardingdiary.service;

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
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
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
    @Transactional(rollbackFor = Exception.class)
    public UUID linkFromTask(AuthenticatedUser user, UUID taskId, LinkIssueRequest request) {
        Task task = linkableTask(user, taskId);
        checkVersion(request.version(), task.getVersion(), "task");
        UUID issueId = exactlyOne(request.issueId(), request.newIssue(), "issueId", "newIssue")
                ? request.issueId()
                : issueService.createIssue(user, openIssue(request.newIssue())).id();
        link(user, taskId, issueId);
        return taskId;
    }

    /** {@code POST /api/issues/{id}/links}. Returns the issue id. */
    @Transactional(rollbackFor = Exception.class)
    public UUID linkFromIssue(AuthenticatedUser user, UUID issueId, LinkTaskRequest request) {
        Issue issue = linkableIssue(user, issueId);
        checkVersion(request.version(), issue.getVersion(), "issue");
        UUID taskId = exactlyOne(request.taskId(), request.newTask(), "taskId", "newTask")
                ? request.taskId()
                : taskService.createTask(user, request.newTask()).id();
        link(user, taskId, issueId);
        return issueId;
    }

    /** {@code DELETE /api/tasks/{id}/links/{issueId}} (version = task version). */
    @Transactional(rollbackFor = Exception.class)
    public void unlinkFromTask(AuthenticatedUser user, UUID taskId, UUID issueId, Long version) {
        Task task = linkableTask(user, taskId);
        checkVersion(version, task.getVersion(), "task");
        unlink(user, taskId, issueId);
    }

    /** {@code DELETE /api/issues/{id}/links/{taskId}} (version = issue version). */
    @Transactional(rollbackFor = Exception.class)
    public void unlinkFromIssue(AuthenticatedUser user, UUID issueId, UUID taskId, Long version) {
        Issue issue = linkableIssue(user, issueId);
        checkVersion(version, issue.getVersion(), "issue");
        unlink(user, taskId, issueId);
    }

    private void link(AuthenticatedUser user, UUID taskId, UUID issueId) {
        // ADR-29 lock order: issue first, then task.
        Issue issue = issueRepository.findByIdForUpdate(issueId)
                .filter(found -> issueService.canView(user, found))
                .orElseThrow(() -> new NotFoundException("ISSUE_NOT_FOUND", "Issue not found."));
        Task task = blockingService.lockTask(linkableTask(user, taskId).getId());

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
        blockingService.recompute(task);
        taskRepository.flush();
    }

    private void unlink(AuthenticatedUser user, UUID taskId, UUID issueId) {
        Issue issue = issueRepository.findByIdForUpdate(issueId)
                .filter(found -> issueService.canView(user, found))
                .orElseThrow(() -> new NotFoundException("ISSUE_NOT_FOUND", "Issue not found."));
        Task task = blockingService.lockTask(linkableTask(user, taskId).getId());
        TaskIssueLink link = linkRepository.findById(new TaskIssueLink.Key(taskId, issueId))
                .orElseThrow(() -> new NotFoundException("LINK_NOT_FOUND", "This task and issue are not linked."));
        if (issue.getStatus().isTerminal() || task.getStatus().isTerminal()) {
            throw new ConflictException("LINK_TARGET_CLOSED",
                    "Links on a resolved issue or a completed task cannot be removed.");
        }
        linkRepository.delete(link);
        linkRepository.flush();
        blockingService.recompute(task);
        taskRepository.flush();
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
        Task task = visibleTask(user, taskId);
        if (!taskPolicy.canLink(user, task)) {
            throw new ForbiddenException("LINK_NOT_ALLOWED", "Only the assigned recruit can change links.");
        }
        return task;
    }

    private Issue linkableIssue(AuthenticatedUser user, UUID issueId) {
        Issue issue = visibleIssue(user, issueId);
        if (!issue.getOwner().getId().equals(user.id())) {
            throw new ForbiddenException("LINK_NOT_ALLOWED", "Only the recruit who reported the issue can change links.");
        }
        return issue;
    }

    private static CreateIssueRequest openIssue(CreateIssueRequest request) {
        if (request.initialStatus() != null && request.initialStatus() != IssueStatus.OPEN) {
            throw new BadRequestException("ISSUE_DRAFT_NOT_LINKABLE", "A new linked issue is created Open.");
        }
        return new CreateIssueRequest(request.entryDate(), request.title(), request.description(),
                request.severity(), IssueStatus.OPEN);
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
