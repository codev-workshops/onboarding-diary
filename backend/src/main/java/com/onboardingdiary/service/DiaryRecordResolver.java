package com.onboardingdiary.service;

import com.onboardingdiary.domain.AdditionalNote;
import com.onboardingdiary.domain.DiaryEntityType;
import com.onboardingdiary.domain.Feedback;
import com.onboardingdiary.domain.Issue;
import com.onboardingdiary.domain.IssueStatus;
import com.onboardingdiary.domain.Task;
import com.onboardingdiary.domain.User;
import com.onboardingdiary.exception.NotFoundException;
import com.onboardingdiary.repository.AdditionalNoteRepository;
import com.onboardingdiary.repository.FeedbackRepository;
import com.onboardingdiary.repository.IssueRepository;
import com.onboardingdiary.repository.TaskRepository;
import com.onboardingdiary.security.AuthenticatedUser;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Resolves a diary record for child endpoints (comments, history) through the record's own access scope.
 * A record the caller cannot see is reported with the record type's not-found code.
 */
@Component
@RequiredArgsConstructor
public class DiaryRecordResolver {

    private final TaskRepository taskRepository;
    private final IssueRepository issueRepository;
    private final FeedbackRepository feedbackRepository;
    private final AdditionalNoteRepository noteRepository;
    private final TaskPermissionPolicy taskPolicy;
    private final IssueService issueService;
    private final FeedbackService feedbackService;
    private final AdditionalNoteService noteService;

    /** The facts child endpoints need about a parent record, independent of its type. */
    public record Parent(DiaryEntityType type, UUID id, boolean published, boolean closed, UUID creatorId,
                         List<UUID> participants) {
        boolean isParticipant(UUID userId) {
            return participants.contains(userId);
        }
    }

    public Parent resolve(AuthenticatedUser user, DiaryEntityType type, UUID id, boolean lock) {
        return switch (type) {
            case TASK -> {
                Optional<Task> task = lock
                        ? taskRepository.findAllByIdForUpdate(List.of(id)).stream().findFirst()
                        : taskRepository.findWithRelationsById(id);
                Task t = task.filter(found -> taskPolicy.canView(user, found))
                        .orElseThrow(() -> new NotFoundException("TASK_NOT_FOUND", "Task not found."));
                yield new Parent(type, id, t.getStatus().isPublished(), t.getStatus().isTerminal(),
                        t.getCreator().getId(), ids(t.getAssignee(), t.getCreator(), t.getManager()));
            }
            case ISSUE -> {
                Optional<Issue> issue = lock ? issueRepository.findByIdForUpdate(id) : issueRepository.findWithRelationsById(id);
                Issue i = issue.filter(found -> issueService.canView(user, found))
                        .orElseThrow(() -> new NotFoundException("ISSUE_NOT_FOUND", "Issue not found."));
                yield new Parent(type, id, i.getStatus() != IssueStatus.DRAFT, i.getStatus().isTerminal(),
                        i.getOwner().getId(), ids(i.getOwner(), i.getManager()));
            }
            case FEEDBACK -> {
                Optional<Feedback> feedback = lock
                        ? feedbackRepository.findByIdForUpdate(id) : feedbackRepository.findWithRelationsById(id);
                Feedback f = feedback.filter(found -> feedbackService.canView(user, found))
                        .orElseThrow(() -> new NotFoundException("FEEDBACK_NOT_FOUND", "Feedback entry not found."));
                yield new Parent(type, id, f.getStatus().isPublished(), f.getStatus().isTerminal(),
                        f.getOwner().getId(), ids(f.getOwner(), f.getManager()));
            }
            case NOTE -> {
                Optional<AdditionalNote> note = lock
                        ? noteRepository.findByIdForUpdate(id) : noteRepository.findWithRelationsById(id);
                AdditionalNote n = note.filter(found -> noteService.canView(user, found))
                        .orElseThrow(() -> new NotFoundException("NOTE_NOT_FOUND", "Note not found."));
                yield new Parent(type, id, n.getStatus().isShared(), n.getStatus().isTerminal(),
                        n.getOwner().getId(), ids(n.getOwner(), n.getManager()));
            }
        };
    }

    private static List<UUID> ids(User... users) {
        return java.util.Arrays.stream(users).filter(u -> u != null).map(User::getId).distinct().toList();
    }

}
