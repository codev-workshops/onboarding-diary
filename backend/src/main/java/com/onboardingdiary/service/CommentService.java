package com.onboardingdiary.service;

import com.onboardingdiary.domain.AdditionalNote;
import com.onboardingdiary.domain.Comment;
import com.onboardingdiary.domain.DiaryEntityType;
import com.onboardingdiary.domain.Feedback;
import com.onboardingdiary.domain.Issue;
import com.onboardingdiary.domain.IssueStatus;
import com.onboardingdiary.domain.Task;
import com.onboardingdiary.domain.User;
import com.onboardingdiary.domain.UserRole;
import com.onboardingdiary.dto.CommentResponse;
import com.onboardingdiary.dto.CreateCommentRequest;
import com.onboardingdiary.dto.UpdateCommentRequest;
import com.onboardingdiary.exception.BadRequestException;
import com.onboardingdiary.exception.ConflictException;
import com.onboardingdiary.exception.ForbiddenException;
import com.onboardingdiary.exception.NotFoundException;
import com.onboardingdiary.repository.AdditionalNoteRepository;
import com.onboardingdiary.repository.CommentRepository;
import com.onboardingdiary.repository.FeedbackRepository;
import com.onboardingdiary.repository.IssueRepository;
import com.onboardingdiary.repository.TaskRepository;
import com.onboardingdiary.repository.UserRepository;
import com.onboardingdiary.security.AuthenticatedUser;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Flat comments on published Tasks/Issues, submitted Feedback and Shared Notes (US-60).
 * Parent access is always checked first; a parent the caller cannot see is reported as not found.
 */
@Service
@RequiredArgsConstructor
public class CommentService {

    public static final Duration EDIT_WINDOW = Duration.ofMinutes(15);

    private final CommentRepository commentRepository;
    private final TaskRepository taskRepository;
    private final IssueRepository issueRepository;
    private final FeedbackRepository feedbackRepository;
    private final AdditionalNoteRepository noteRepository;
    private final UserRepository userRepository;
    private final TaskPermissionPolicy taskPolicy;
    private final IssueService issueService;
    private final FeedbackService feedbackService;
    private final AdditionalNoteService noteService;
    private final Clock clock;

    /** The commentable facts of a parent record, independent of its type. */
    record Parent(DiaryEntityType type, UUID id, boolean published, boolean closed, List<UUID> participants) {
        boolean isParticipant(UUID userId) {
            return participants.contains(userId);
        }
    }

    @Transactional(readOnly = true)
    public List<CommentResponse> list(AuthenticatedUser user, DiaryEntityType type, UUID parentId) {
        Parent parent = resolve(user, type, parentId, false);
        if (!parent.published()) {
            return List.of();
        }
        return commentRepository.findActive(type, parentId).stream()
                .map(comment -> toResponse(user, parent, comment))
                .toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public CommentResponse add(AuthenticatedUser user, DiaryEntityType type, UUID parentId, CreateCommentRequest request) {
        Parent parent = resolve(user, type, parentId, true);
        requireParticipant(user, parent);
        if (!parent.published()) {
            throw new BadRequestException("RECORD_NOT_PUBLISHED", "Comments can only be added to published records.");
        }
        requireOpen(parent);
        Comment saved = commentRepository.saveAndFlush(newComment(type, parentId,
                userRepository.getReferenceById(user.id()), body(request.body())));
        return toResponse(user, parent, saved);
    }

    // READ COMMITTED: the comment is read before its parent is locked.
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public CommentResponse update(AuthenticatedUser user, UUID commentId, UpdateCommentRequest request) {
        Comment comment = commentRepository.findActiveById(commentId).orElseThrow(CommentService::notFound);
        Parent parent = requireModifiable(user, comment, request.version());
        comment.setBody(body(request.body()));
        Comment saved = commentRepository.saveAndFlush(comment);
        return toResponse(user, parent, saved);
    }

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public void delete(AuthenticatedUser user, UUID commentId, Long version) {
        Comment comment = commentRepository.findActiveById(commentId).orElseThrow(CommentService::notFound);
        requireModifiable(user, comment, version);
        comment.setDeletedAt(clock.instant());
        commentRepository.saveAndFlush(comment);
    }

    static Comment newComment(DiaryEntityType type, UUID parentId, User author, String body) {
        Comment comment = new Comment();
        comment.setEntityType(type);
        comment.setEntityId(parentId);
        comment.setAuthor(author);
        comment.setBody(body);
        return comment;
    }

    /** Trims and validates a comment body; null/blank → null when {@code optional}. */
    static String body(String raw) {
        String trimmed = raw == null ? "" : raw.trim();
        if (trimmed.isEmpty()) {
            throw new BadRequestException("VALIDATION_ERROR", "Comment cannot be empty.");
        }
        if (trimmed.length() > 2000) {
            throw new BadRequestException("VALIDATION_ERROR", "Comments can be at most 2,000 characters.");
        }
        return trimmed;
    }

    private Parent requireModifiable(AuthenticatedUser user, Comment comment, Long version) {
        Parent parent = resolve(user, comment.getEntityType(), comment.getEntityId(), true);
        if (!comment.getAuthor().getId().equals(user.id())) {
            throw new ForbiddenException("COMMENT_NOT_ALLOWED", "Only the author can change this comment.");
        }
        requireOpen(parent);
        if (!clock.instant().isBefore(editableUntil(comment))) {
            throw new BadRequestException("COMMENT_EDIT_WINDOW_EXPIRED",
                    "Comments can only be edited or deleted within 15 minutes of posting.");
        }
        if (version == null || !version.equals(comment.getVersion())) {
            throw new ConflictException("OPTIMISTIC_LOCK_CONFLICT",
                    "This comment was modified by another session. Please reload and try again.");
        }
        return parent;
    }

    private static void requireParticipant(AuthenticatedUser user, Parent parent) {
        if (user.role() == UserRole.ADMIN || !parent.isParticipant(user.id())) {
            throw new ForbiddenException("COMMENT_NOT_ALLOWED", "You can read but not add comments on this record.");
        }
    }

    private static void requireOpen(Parent parent) {
        if (parent.closed()) {
            throw new BadRequestException("RECORD_CLOSED", "Closed or completed records accept no new comments.");
        }
    }

    private Parent resolve(AuthenticatedUser user, DiaryEntityType type, UUID id, boolean lock) {
        return switch (type) {
            case TASK -> {
                Optional<Task> task = lock
                        ? taskRepository.findAllByIdForUpdate(List.of(id)).stream().findFirst()
                        : taskRepository.findWithRelationsById(id);
                Task t = task.filter(found -> taskPolicy.canView(user, found))
                        .orElseThrow(() -> new NotFoundException("TASK_NOT_FOUND", "Task not found."));
                yield new Parent(type, id, t.getStatus().isPublished(), t.getStatus().isTerminal(),
                        ids(t.getAssignee(), t.getCreator(), t.getManager()));
            }
            case ISSUE -> {
                Optional<Issue> issue = lock ? issueRepository.findByIdForUpdate(id) : issueRepository.findWithRelationsById(id);
                Issue i = issue.filter(found -> issueService.canView(user, found))
                        .orElseThrow(() -> new NotFoundException("ISSUE_NOT_FOUND", "Issue not found."));
                yield new Parent(type, id, i.getStatus() != IssueStatus.DRAFT, i.getStatus().isTerminal(),
                        ids(i.getOwner(), i.getManager()));
            }
            case FEEDBACK -> {
                Optional<Feedback> feedback = lock
                        ? feedbackRepository.findByIdForUpdate(id) : feedbackRepository.findWithRelationsById(id);
                Feedback f = feedback.filter(found -> feedbackService.canView(user, found))
                        .orElseThrow(() -> new NotFoundException("FEEDBACK_NOT_FOUND", "Feedback entry not found."));
                yield new Parent(type, id, f.getStatus().isPublished(), f.getStatus().isTerminal(),
                        ids(f.getOwner(), f.getManager()));
            }
            case NOTE -> {
                Optional<AdditionalNote> note = lock
                        ? noteRepository.findByIdForUpdate(id) : noteRepository.findWithRelationsById(id);
                AdditionalNote n = note.filter(found -> noteService.canView(user, found))
                        .orElseThrow(() -> new NotFoundException("NOTE_NOT_FOUND", "Note not found."));
                yield new Parent(type, id, n.getStatus().isShared(), n.getStatus().isTerminal(),
                        ids(n.getOwner(), n.getManager()));
            }
        };
    }

    private static List<UUID> ids(User... users) {
        return java.util.Arrays.stream(users).filter(u -> u != null).map(User::getId).distinct().toList();
    }

    private static Instant editableUntil(Comment comment) {
        return comment.getCreatedAt().plus(EDIT_WINDOW);
    }

    private CommentResponse toResponse(AuthenticatedUser user, Parent parent, Comment comment) {
        Instant until = editableUntil(comment);
        User author = comment.getAuthor();
        boolean canModify = author.getId().equals(user.id()) && !parent.closed() && clock.instant().isBefore(until);
        boolean edited = comment.getUpdatedAt() != null && comment.getUpdatedAt().isAfter(comment.getCreatedAt());
        return new CommentResponse(comment.getId(), author.getId(), author.getName(), author.getRole().name(),
                comment.getBody(), comment.getCreatedAt(), comment.getUpdatedAt(), edited, until, canModify,
                comment.getVersion());
    }

    private static NotFoundException notFound() {
        return new NotFoundException("COMMENT_NOT_FOUND", "Comment not found.");
    }
}
