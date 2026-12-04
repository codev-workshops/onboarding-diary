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
    private final UserRepository userRepository;
    private final DiaryRecordResolver records;
    private final Clock clock;
    private final AuditRecorder auditRecorder;

    @Transactional(readOnly = true)
    public List<CommentResponse> list(AuthenticatedUser user, DiaryEntityType type, UUID parentId) {
        DiaryRecordResolver.Parent parent = records.resolve(user, type, parentId, false);
        if (!parent.published()) {
            return List.of();
        }
        return commentRepository.findActive(type, parentId).stream()
                .map(comment -> toResponse(user, parent, comment))
                .toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public CommentResponse add(AuthenticatedUser user, DiaryEntityType type, UUID parentId, CreateCommentRequest request) {
        DiaryRecordResolver.Parent parent = records.resolve(user, type, parentId, true);
        requireParticipant(user, parent);
        if (!parent.published()) {
            throw new BadRequestException("RECORD_NOT_PUBLISHED", "Comments can only be added to published records.");
        }
        requireOpen(parent);
        Comment saved = commentRepository.saveAndFlush(newComment(type, parentId,
                userRepository.getReferenceById(user.id()), body(request.body())));
        auditRecorder.record(type, parentId, user.id(), false, AuditRecorder.COMMENT, null, saved.getBody());
        return toResponse(user, parent, saved);
    }

    // READ COMMITTED: the comment is read before its parent is locked.
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public CommentResponse update(AuthenticatedUser user, UUID commentId, UpdateCommentRequest request) {
        Comment comment = commentRepository.findActiveById(commentId).orElseThrow(CommentService::notFound);
        DiaryRecordResolver.Parent parent = requireModifiable(user, comment, request.version());
        String previous = comment.getBody();
        String body = body(request.body());
        if (body.equals(previous)) {
            return toResponse(user, parent, comment);
        }
        comment.setBody(body);
        auditRecorder.record(parent.type(), parent.id(), user.id(), false, AuditRecorder.COMMENT, previous, body);
        Comment saved = commentRepository.saveAndFlush(comment);
        return toResponse(user, parent, saved);
    }

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public void delete(AuthenticatedUser user, UUID commentId, Long version) {
        Comment comment = commentRepository.findActiveById(commentId).orElseThrow(CommentService::notFound);
        DiaryRecordResolver.Parent parent = requireModifiable(user, comment, version);
        comment.setDeletedAt(clock.instant());
        auditRecorder.record(parent.type(), parent.id(), user.id(), false, AuditRecorder.COMMENT, comment.getBody(), null);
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

    private DiaryRecordResolver.Parent requireModifiable(AuthenticatedUser user, Comment comment, Long version) {
        DiaryRecordResolver.Parent parent = records.resolve(user, comment.getEntityType(), comment.getEntityId(), true);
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

    private static void requireParticipant(AuthenticatedUser user, DiaryRecordResolver.Parent parent) {
        if (user.role() == UserRole.ADMIN || !parent.isParticipant(user.id())) {
            throw new ForbiddenException("COMMENT_NOT_ALLOWED", "You can read but not add comments on this record.");
        }
    }

    private static void requireOpen(DiaryRecordResolver.Parent parent) {
        if (parent.closed()) {
            throw new BadRequestException("RECORD_CLOSED", "Closed or completed records accept no new comments.");
        }
    }

    private static Instant editableUntil(Comment comment) {
        return comment.getCreatedAt().plus(EDIT_WINDOW);
    }

    private CommentResponse toResponse(AuthenticatedUser user, DiaryRecordResolver.Parent parent, Comment comment) {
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
