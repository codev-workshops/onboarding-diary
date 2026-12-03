package com.onboardingdiary.service;

import com.onboardingdiary.domain.DiaryEntityType;
import com.onboardingdiary.domain.Feedback;
import com.onboardingdiary.domain.FeedbackStatus;
import com.onboardingdiary.domain.FeedbackType;
import com.onboardingdiary.domain.User;
import com.onboardingdiary.domain.UserRole;
import com.onboardingdiary.dto.AcknowledgeRequest;
import com.onboardingdiary.dto.CreateFeedbackRequest;
import com.onboardingdiary.dto.FeedbackResponse;
import com.onboardingdiary.dto.PageResponse;
import com.onboardingdiary.dto.PaginationUtils;
import com.onboardingdiary.dto.UpdateFeedbackRequest;
import com.onboardingdiary.dto.VersionActionRequest;
import com.onboardingdiary.exception.BadRequestException;
import com.onboardingdiary.exception.ConflictException;
import com.onboardingdiary.exception.ForbiddenException;
import com.onboardingdiary.exception.NotFoundException;
import com.onboardingdiary.export.FeedbackCsvExporter;
import com.onboardingdiary.repository.CommentRepository;
import com.onboardingdiary.repository.FeedbackRepository;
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
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class FeedbackService {

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "entryDate", "createdAt", "updatedAt", "subject", "status", "type"
    );

    private static final Sort DEFAULT_SORT = Sort.by(
            Sort.Order.desc("entryDate"),
            Sort.Order.desc("createdAt")
    );

    private final FeedbackRepository feedbackRepository;
    private final UserRepository userRepository;
    private final FeedbackCsvExporter feedbackCsvExporter;
    private final CommentRepository commentRepository;
    private final DiaryChildCleaner childCleaner;
    private final AuditRecorder auditRecorder;

    @Transactional(readOnly = true)
    public PageResponse<FeedbackResponse> listFeedback(
            AuthenticatedUser currentUser,
            List<FeedbackStatus> statuses,
            List<FeedbackType> types,
            LocalDate from,
            LocalDate to,
            UUID recruitId,
            UUID departmentId,
            String query,
            Pageable pageable
    ) {
        validateDateRange(from, to);
        Pageable sanitized = PaginationUtils.sanitize(pageable, ALLOWED_SORT_FIELDS, DEFAULT_SORT);
        Specification<Feedback> spec = buildSpec(
                currentUser, statuses, types, from, to, recruitId, departmentId, query
        );
        Page<Feedback> page = feedbackRepository.findAll(spec, sanitized);
        return PageResponse.from(page.map(this::toResponse));
    }

    @Transactional(readOnly = true)
    public List<FeedbackResponse> listAllFeedback(
            AuthenticatedUser currentUser,
            List<FeedbackStatus> statuses,
            List<FeedbackType> types,
            LocalDate from,
            LocalDate to,
            UUID recruitId,
            UUID departmentId,
            String query
    ) {
        validateDateRange(from, to);
        Specification<Feedback> spec = buildSpec(
                currentUser, statuses, types, from, to, recruitId, departmentId, query
        );
        return feedbackRepository.findAll(spec, DEFAULT_SORT)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public byte[] exportFeedbackCsv(
            AuthenticatedUser currentUser,
            List<FeedbackStatus> statuses,
            List<FeedbackType> types,
            LocalDate from,
            LocalDate to,
            UUID recruitId,
            UUID departmentId,
            String query
    ) {
        List<FeedbackResponse> rows = listAllFeedback(currentUser, statuses, types, from, to, recruitId, departmentId, query);
        boolean includeRecruitColumn = currentUser.role() != UserRole.RECRUIT;
        return feedbackCsvExporter.export(rows, includeRecruitColumn);
    }

    @Transactional(readOnly = true)
    public FeedbackResponse getFeedback(AuthenticatedUser currentUser, UUID feedbackId) {
        Feedback feedback = feedbackRepository.findWithRelationsById(feedbackId)
                .orElseThrow(() -> new NotFoundException("FEEDBACK_NOT_FOUND", "Feedback entry not found."));
        if (!canView(currentUser, feedback)) {
            throw new NotFoundException("FEEDBACK_NOT_FOUND", "Feedback entry not found.");
        }
        return toResponse(feedback);
    }

    @Transactional(rollbackFor = Exception.class)
    public FeedbackResponse createFeedback(AuthenticatedUser currentUser, CreateFeedbackRequest request) {
        if (currentUser.role() != UserRole.RECRUIT) {
            throw new ForbiddenException("RECRUIT_ONLY", "Only recruits can create onboarding feedback.");
        }
        FeedbackStatus initialStatus = request.initialStatus() == null ? FeedbackStatus.DRAFT : request.initialStatus();
        if (initialStatus != FeedbackStatus.DRAFT && initialStatus != FeedbackStatus.SUBMITTED) {
            throw new BadRequestException(
                    "INVALID_INITIAL_STATUS",
                    "New feedback must start in Draft or Submitted status."
            );
        }

        User owner = userRepository.findWithRelationsById(currentUser.id())
                .orElseThrow(() -> new NotFoundException("USER_NOT_FOUND", "User account not found."));

        Feedback feedback = new Feedback();
        feedback.setOwner(owner);
        feedback.setEntryDate(request.entryDate());
        feedback.setSubject(request.subject().trim());
        feedback.setType(request.type());
        feedback.setDetails(request.details().trim());
        feedback.setStatus(initialStatus);

        if (initialStatus.isPublished()) {
            feedback.setDepartment(owner.getDepartment());
            feedback.setManager(owner.getManager());
        }

        Feedback saved = feedbackRepository.saveAndFlush(feedback);
        auditRecorder.created(DiaryEntityType.FEEDBACK, saved.getId(), currentUser.id(),
                !initialStatus.isPublished(), saved.getSubject());
        return toResponse(saved);
    }

    @Transactional(rollbackFor = Exception.class)
    public FeedbackResponse updateFeedback(
            AuthenticatedUser currentUser,
            UUID feedbackId,
            UpdateFeedbackRequest request
    ) {
        Feedback feedback = loadOwnedMutableFeedback(currentUser, feedbackId, request.version());
        Map<String, String> before = AuditRecorder.snapshot(feedback);

        if (request.entryDate() != null) {
            feedback.setEntryDate(request.entryDate());
        }
        if (request.subject() != null) {
            String trimmed = request.subject().trim();
            if (trimmed.isEmpty()) {
                throw new BadRequestException("INVALID_SUBJECT", "Feedback subject cannot be blank.");
            }
            feedback.setSubject(trimmed);
        }
        if (request.type() != null) {
            feedback.setType(request.type());
        }
        if (request.details() != null) {
            String trimmed = request.details().trim();
            if (trimmed.isEmpty()) {
                throw new BadRequestException("INVALID_DETAILS", "Feedback details cannot be blank.");
            }
            feedback.setDetails(trimmed);
        }
        if (request.status() != null && request.status() != feedback.getStatus()) {
            applyTransition(currentUser, feedback, request.status());
        }

        return toResponse(saveAudited(currentUser, feedback, before));
    }

    @Transactional(rollbackFor = Exception.class)
    public FeedbackResponse closeFeedback(
            AuthenticatedUser currentUser,
            UUID feedbackId,
            VersionActionRequest request
    ) {
        Feedback feedback = loadOwnedMutableFeedback(currentUser, feedbackId, request.version());
        Map<String, String> before = AuditRecorder.snapshot(feedback);
        applyTransition(currentUser, feedback, FeedbackStatus.CLOSED);
        return toResponse(saveAudited(currentUser, feedback, before));
    }

    /** Manager "Acknowledge & close" with an optional comment in the same transaction (US-61). */
    @Transactional(rollbackFor = Exception.class)
    public FeedbackResponse acknowledgeFeedback(AuthenticatedUser currentUser, UUID feedbackId, AcknowledgeRequest request) {
        if (currentUser.role() != UserRole.MANAGER) {
            throw new ForbiddenException("MANAGER_ONLY", "Only managers can acknowledge feedback.");
        }
        Feedback feedback = feedbackRepository.findByIdForUpdate(feedbackId)
                .filter(found -> canView(currentUser, found))
                .orElseThrow(() -> new NotFoundException("FEEDBACK_NOT_FOUND", "Feedback entry not found."));
        if (feedback.getStatus().isTerminal()) {
            throw new ConflictException("TERMINAL_STATE_IMMUTABLE", "Closed feedback cannot be modified.");
        }
        if (!request.version().equals(feedback.getVersion())) {
            throw new ConflictException(
                    "OPTIMISTIC_LOCK_CONFLICT",
                    "This feedback was modified by another session. Please reload and try again."
            );
        }
        Map<String, String> before = AuditRecorder.snapshot(feedback);
        if (request.comment() != null && !request.comment().isBlank()) {
            String body = CommentService.body(request.comment());
            commentRepository.save(CommentService.newComment(DiaryEntityType.FEEDBACK, feedbackId,
                    userRepository.getReferenceById(currentUser.id()), body));
            auditRecorder.record(DiaryEntityType.FEEDBACK, feedbackId, currentUser.id(), false,
                    AuditRecorder.COMMENT, null, body);
        }
        applyTransition(currentUser, feedback, FeedbackStatus.CLOSED);
        return toResponse(saveAudited(currentUser, feedback, before));
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteFeedback(AuthenticatedUser currentUser, UUID feedbackId) {
        if (currentUser.role() != UserRole.RECRUIT) {
            throw new ForbiddenException("RECRUIT_ONLY", "Only recruits can delete onboarding feedback.");
        }
        Feedback feedback = feedbackRepository.findWithRelationsById(feedbackId)
                .orElseThrow(() -> new NotFoundException("FEEDBACK_NOT_FOUND", "Feedback entry not found."));
        if (!feedback.getOwner().getId().equals(currentUser.id())) {
            throw new NotFoundException("FEEDBACK_NOT_FOUND", "Feedback entry not found.");
        }
        if (feedback.getStatus() != FeedbackStatus.DRAFT) {
            throw new ConflictException(
                    "DELETE_NOT_ALLOWED",
                    "Only draft feedback can be deleted."
            );
        }
        childCleaner.deleteChildren(DiaryEntityType.FEEDBACK, feedbackId);
        feedbackRepository.delete(feedback);
        feedbackRepository.flush();
    }

    private Feedback loadOwnedMutableFeedback(AuthenticatedUser currentUser, UUID feedbackId, Long version) {
        if (currentUser.role() != UserRole.RECRUIT) {
            throw new ForbiddenException("RECRUIT_ONLY", "Only recruits can modify onboarding feedback.");
        }
        Feedback feedback = feedbackRepository.findWithRelationsById(feedbackId)
                .orElseThrow(() -> new NotFoundException("FEEDBACK_NOT_FOUND", "Feedback entry not found."));
        if (!feedback.getOwner().getId().equals(currentUser.id())) {
            throw new NotFoundException("FEEDBACK_NOT_FOUND", "Feedback entry not found.");
        }
        if (feedback.getStatus().isTerminal()) {
            throw new ConflictException(
                    "TERMINAL_STATE_IMMUTABLE",
                    "Closed feedback cannot be modified."
            );
        }
        if (version == null || !version.equals(feedback.getVersion())) {
            throw new ConflictException(
                    "OPTIMISTIC_LOCK_CONFLICT",
                    "This feedback entry was modified by another session. Please reload and try again."
            );
        }
        return feedback;
    }

    private Feedback saveAudited(AuthenticatedUser currentUser, Feedback feedback, Map<String, String> before) {
        Feedback saved = feedbackRepository.saveAndFlush(feedback);
        auditRecorder.changes(DiaryEntityType.FEEDBACK, saved.getId(), currentUser.id(),
                !saved.getStatus().isPublished(), before, AuditRecorder.snapshot(saved));
        return saved;
    }

    private void applyTransition(AuthenticatedUser currentUser, Feedback feedback, FeedbackStatus targetStatus) {
        FeedbackStatus currentStatus = feedback.getStatus();
        if (!currentStatus.canTransitionTo(targetStatus)) {
            throw new ConflictException(
                    "INVALID_STATE_TRANSITION",
                    "Cannot transition feedback from " + formatStatus(currentStatus)
                            + " to " + formatStatus(targetStatus) + "."
            );
        }
        if (!currentStatus.isPublished() && targetStatus.isPublished()) {
            User owner = userRepository.findWithRelationsById(currentUser.id())
                    .orElseThrow(() -> new NotFoundException("USER_NOT_FOUND", "User account not found."));
            feedback.setDepartment(owner.getDepartment());
            feedback.setManager(owner.getManager());
        }
        feedback.setStatus(targetStatus);
    }

    private Specification<Feedback> buildSpec(
            AuthenticatedUser currentUser,
            List<FeedbackStatus> statuses,
            List<FeedbackType> types,
            LocalDate from,
            LocalDate to,
            UUID recruitId,
            UUID departmentId,
            String query
    ) {
        return (root, cq, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (currentUser.role() == UserRole.RECRUIT) {
                predicates.add(cb.equal(root.get("owner").get("id"), currentUser.id()));
            } else if (currentUser.role() == UserRole.MANAGER) {
                predicates.add(cb.notEqual(root.get("status"), FeedbackStatus.DRAFT));
                predicates.add(cb.equal(root.get("manager").get("id"), currentUser.id()));
            } else if (currentUser.role() == UserRole.ADMIN) {
                predicates.add(cb.notEqual(root.get("status"), FeedbackStatus.DRAFT));
            } else {
                predicates.add(cb.disjunction());
            }

            if (statuses != null && !statuses.isEmpty()) {
                predicates.add(root.get("status").in(statuses));
            }
            if (types != null && !types.isEmpty()) {
                predicates.add(root.get("type").in(types));
            }
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("entryDate"), from));
            }
            if (to != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("entryDate"), to));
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
                    Join<Feedback, User> ownerJoin = root.join("owner", JoinType.LEFT);
                    predicates.add(cb.or(
                            cb.like(cb.lower(root.get("subject")), pattern, '\\'),
                            cb.like(cb.lower(root.get("details")), pattern, '\\'),
                            cb.like(cb.lower(ownerJoin.get("name")), pattern, '\\'),
                            cb.like(cb.lower(ownerJoin.get("email")), pattern, '\\')
                    ));
                } else {
                    predicates.add(cb.or(
                            cb.like(cb.lower(root.get("subject")), pattern, '\\'),
                            cb.like(cb.lower(root.get("details")), pattern, '\\')
                    ));
                }
            }

            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    boolean canView(AuthenticatedUser currentUser, Feedback feedback) {
        return switch (currentUser.role()) {
            case RECRUIT -> feedback.getOwner().getId().equals(currentUser.id());
            case MANAGER -> feedback.getStatus().isPublished()
                    && feedback.getManager() != null
                    && feedback.getManager().getId().equals(currentUser.id());
            case ADMIN -> feedback.getStatus().isPublished();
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

    private String formatStatus(FeedbackStatus status) {
        return switch (status) {
            case DRAFT -> "Draft";
            case SUBMITTED -> "Submitted";
            case CLOSED -> "Closed";
        };
    }

    private FeedbackResponse toResponse(Feedback feedback) {
        return new FeedbackResponse(
                feedback.getId(),
                feedback.getOwner().getId(),
                feedback.getOwner().getName(),
                feedback.getOwner().getEmail(),
                feedback.getEntryDate(),
                feedback.getSubject(),
                feedback.getType(),
                feedback.getDetails(),
                feedback.getStatus(),
                feedback.getDepartment() != null ? feedback.getDepartment().getId() : null,
                feedback.getDepartment() != null ? feedback.getDepartment().getName() : null,
                feedback.getManager() != null ? feedback.getManager().getId() : null,
                feedback.getManager() != null ? feedback.getManager().getName() : null,
                feedback.getVersion(),
                feedback.getCreatedAt(),
                feedback.getUpdatedAt()
        );
    }
}
