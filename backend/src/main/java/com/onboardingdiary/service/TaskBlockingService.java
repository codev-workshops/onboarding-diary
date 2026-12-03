package com.onboardingdiary.service;

import com.onboardingdiary.domain.DiaryEntityType;
import com.onboardingdiary.domain.Issue;
import com.onboardingdiary.domain.IssueStatus;
import com.onboardingdiary.domain.Task;
import com.onboardingdiary.domain.TaskIssueLink;
import com.onboardingdiary.domain.TaskStatus;
import com.onboardingdiary.repository.IssueRepository;
import com.onboardingdiary.repository.TaskIssueLinkRepository;
import com.onboardingdiary.repository.TaskRepository;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The single place that moves tasks into and out of {@link TaskStatus#BLOCKED} (ADR-29).
 * Lock order is always: issue(s) first, then tasks ordered by id.
 */
@Service
@RequiredArgsConstructor
public class TaskBlockingService {

    static final Set<IssueStatus> OPEN_ISSUE_STATUSES = Set.of(IssueStatus.OPEN, IssueStatus.IN_PROGRESS);

    private final TaskRepository taskRepository;
    private final IssueRepository issueRepository;
    private final TaskIssueLinkRepository linkRepository;
    private final AuditRecorder auditRecorder;

    /** Locks every issue linked to the task, in id order, before the task itself is locked. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockLinkedIssues(UUID taskId) {
        linkRepository.findByTaskId(taskId).stream()
                .map(TaskIssueLink::getIssue)
                .map(Issue::getId)
                .sorted(Comparator.comparing(UUID::toString))
                .forEach(issueRepository::findByIdForUpdate);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Task lockTask(UUID taskId) {
        return taskRepository.findAllByIdForUpdate(List.of(taskId)).stream().findFirst()
                .orElseThrow(() -> new IllegalStateException("Task vanished while locking: " + taskId));
    }

    public boolean hasOpenIssue(UUID taskId) {
        return linkRepository.countByTaskIdAndIssueStatusIn(taskId, OPEN_ISSUE_STATUSES) > 0;
    }

    /** Status a draft task enters when it is published. */
    public TaskStatus publishedStatus(UUID taskId) {
        return hasOpenIssue(taskId) ? TaskStatus.BLOCKED : TaskStatus.TODO;
    }

    /**
     * Re-evaluates one already-locked task. Returns true when its status changed; the automatic change is recorded
     * in the task's history under the user whose request triggered it.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean recompute(Task task, UUID actorId) {
        TaskStatus status = task.getStatus();
        boolean open = hasOpenIssue(task.getId());
        TaskStatus target = null;
        if (open && (status == TaskStatus.TODO || status == TaskStatus.IN_PROGRESS)) {
            target = TaskStatus.BLOCKED;
        } else if (!open && status == TaskStatus.BLOCKED) {
            target = TaskStatus.IN_PROGRESS;
        }
        if (target == null) {
            return false;
        }
        task.setStatus(target);
        auditRecorder.record(DiaryEntityType.TASK, task.getId(), actorId, false, AuditRecorder.STATUS,
                AuditRecorder.label(status), AuditRecorder.label(target));
        return true;
    }

    /** After an (already locked) issue resolves or loses links: locks and re-evaluates its tasks in id order. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recomputeTasksOf(UUID issueId, UUID actorId) {
        List<UUID> taskIds = linkRepository.findTaskIdsByIssueId(issueId);
        if (taskIds.isEmpty()) {
            return;
        }
        taskRepository.findAllByIdForUpdate(taskIds).forEach(task -> recompute(task, actorId));
        taskRepository.flush();
    }
}
