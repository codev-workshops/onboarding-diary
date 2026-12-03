package com.onboardingdiary.service;

import com.onboardingdiary.domain.AdditionalNote;
import com.onboardingdiary.domain.DiaryEntityType;
import com.onboardingdiary.domain.NoteStatus;
import com.onboardingdiary.domain.User;
import com.onboardingdiary.domain.UserRole;
import com.onboardingdiary.dto.AcknowledgeRequest;
import com.onboardingdiary.dto.AdditionalNoteResponse;
import com.onboardingdiary.dto.CreateAdditionalNoteRequest;
import com.onboardingdiary.dto.PageResponse;
import com.onboardingdiary.dto.PaginationUtils;
import com.onboardingdiary.dto.UpdateAdditionalNoteRequest;
import com.onboardingdiary.exception.BadRequestException;
import com.onboardingdiary.exception.ConflictException;
import com.onboardingdiary.exception.ForbiddenException;
import com.onboardingdiary.exception.NotFoundException;
import com.onboardingdiary.export.AdditionalNoteCsvExporter;
import com.onboardingdiary.repository.AdditionalNoteRepository;
import com.onboardingdiary.repository.CommentRepository;
import com.onboardingdiary.repository.UserRepository;
import com.onboardingdiary.security.AuthenticatedUser;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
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
public class AdditionalNoteService {

    private static final int MAX_TAGS = 20;
    private static final int MAX_TAG_LENGTH = 30;

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "entryDate", "createdAt", "updatedAt", "title", "status"
    );

    private static final Sort DEFAULT_SORT = Sort.by(
            Sort.Order.desc("entryDate"),
            Sort.Order.desc("createdAt")
    );

    private final AdditionalNoteRepository noteRepository;
    private final UserRepository userRepository;
    private final AdditionalNoteCsvExporter noteCsvExporter;
    private final CommentRepository commentRepository;
    private final DiaryChildCleaner childCleaner;
    private final AuditRecorder auditRecorder;
    private final EntityManager entityManager;

    @Transactional(readOnly = true)
    public PageResponse<AdditionalNoteResponse> listNotes(
            AuthenticatedUser currentUser,
            List<NoteStatus> statuses,
            String tag,
            LocalDate from,
            LocalDate to,
            UUID recruitId,
            UUID departmentId,
            String query,
            Pageable pageable
    ) {
        validateDateRange(from, to);
        Pageable sanitized = PaginationUtils.sanitize(pageable, ALLOWED_SORT_FIELDS, DEFAULT_SORT);
        Specification<AdditionalNote> spec = buildSpec(
                currentUser, statuses, tag, from, to, recruitId, departmentId, query
        );
        Page<AdditionalNote> page = noteRepository.findAll(spec, sanitized);
        return PageResponse.from(page.map(this::toResponse));
    }

    @Transactional(readOnly = true)
    public List<AdditionalNoteResponse> listAllNotes(
            AuthenticatedUser currentUser,
            List<NoteStatus> statuses,
            String tag,
            LocalDate from,
            LocalDate to,
            UUID recruitId,
            UUID departmentId,
            String query
    ) {
        validateDateRange(from, to);
        Specification<AdditionalNote> spec = buildSpec(
                currentUser, statuses, tag, from, to, recruitId, departmentId, query
        );
        return noteRepository.findAll(spec, DEFAULT_SORT)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public byte[] exportNotesCsv(
            AuthenticatedUser currentUser,
            List<NoteStatus> statuses,
            String tag,
            LocalDate from,
            LocalDate to,
            UUID recruitId,
            UUID departmentId,
            String query
    ) {
        List<AdditionalNoteResponse> rows = listAllNotes(currentUser, statuses, tag, from, to, recruitId, departmentId, query);
        boolean includeRecruitColumn = currentUser.role() != UserRole.RECRUIT;
        return noteCsvExporter.export(rows, includeRecruitColumn);
    }

    @Transactional(readOnly = true)
    public AdditionalNoteResponse getNote(AuthenticatedUser currentUser, UUID noteId) {
        AdditionalNote note = noteRepository.findWithRelationsById(noteId)
                .orElseThrow(() -> new NotFoundException("NOTE_NOT_FOUND", "Note not found."));
        if (!canView(currentUser, note)) {
            throw new NotFoundException("NOTE_NOT_FOUND", "Note not found.");
        }
        return toResponse(note);
    }

    @Transactional(rollbackFor = Exception.class)
    public AdditionalNoteResponse createNote(AuthenticatedUser currentUser, CreateAdditionalNoteRequest request) {
        if (currentUser.role() != UserRole.RECRUIT) {
            throw new ForbiddenException("RECRUIT_ONLY", "Only recruits can create additional notes.");
        }
        User owner = userRepository.findWithRelationsById(currentUser.id())
                .orElseThrow(() -> new NotFoundException("USER_NOT_FOUND", "User account not found."));

        AdditionalNote note = new AdditionalNote();
        note.setOwner(owner);
        note.setEntryDate(request.entryDate());
        note.setTitle(request.title().trim());
        note.setContent(request.content().trim());
        note.setStatus(NoteStatus.PRIVATE);
        note.setTags(normalizeTags(request.tags()));

        AdditionalNote saved = noteRepository.saveAndFlush(note);
        auditRecorder.created(DiaryEntityType.NOTE, saved.getId(), currentUser.id(), true, saved.getTitle());
        return toResponse(saved);
    }

    @Transactional(rollbackFor = Exception.class)
    public AdditionalNoteResponse updateNote(
            AuthenticatedUser currentUser,
            UUID noteId,
            UpdateAdditionalNoteRequest request
    ) {
        AdditionalNote note = loadOwnedMutableNote(currentUser, noteId, request.version());
        Map<String, String> before = AuditRecorder.snapshot(note);
        applyContentUpdates(note, request);
        return toResponse(saveAudited(currentUser, note, before));
    }

    @Transactional(rollbackFor = Exception.class)
    public AdditionalNoteResponse shareNote(
            AuthenticatedUser currentUser,
            UUID noteId,
            UpdateAdditionalNoteRequest request
    ) {
        AdditionalNote note = loadOwnedMutableNote(currentUser, noteId, request.version());
        Map<String, String> before = AuditRecorder.snapshot(note);
        applyContentUpdates(note, request);
        applyTransition(currentUser, note, NoteStatus.SHARED_WITH_MANAGER);
        return toResponse(saveAudited(currentUser, note, before));
    }

    @Transactional(rollbackFor = Exception.class)
    public AdditionalNoteResponse closeNote(
            AuthenticatedUser currentUser,
            UUID noteId,
            UpdateAdditionalNoteRequest request
    ) {
        AdditionalNote note = loadOwnedMutableNote(currentUser, noteId, request.version());
        Map<String, String> before = AuditRecorder.snapshot(note);
        applyContentUpdates(note, request);
        applyTransition(currentUser, note, NoteStatus.CLOSED);
        return toResponse(saveAudited(currentUser, note, before));
    }

    /** Manager "Acknowledge & close" on a Shared Note with an optional comment (US-61). */
    @Transactional(rollbackFor = Exception.class)
    public AdditionalNoteResponse acknowledgeNote(AuthenticatedUser currentUser, UUID noteId, AcknowledgeRequest request) {
        if (currentUser.role() != UserRole.MANAGER) {
            throw new ForbiddenException("MANAGER_ONLY", "Only managers can acknowledge notes.");
        }
        AdditionalNote note = noteRepository.findByIdForUpdate(noteId)
                .filter(found -> canView(currentUser, found))
                .orElseThrow(() -> new NotFoundException("NOTE_NOT_FOUND", "Note not found."));
        if (note.getStatus().isTerminal()) {
            throw new ConflictException("TERMINAL_STATE_IMMUTABLE", "Closed notes cannot be modified.");
        }
        if (!request.version().equals(note.getVersion())) {
            throw new ConflictException(
                    "OPTIMISTIC_LOCK_CONFLICT",
                    "This note was modified by another session. Please reload and try again."
            );
        }
        Map<String, String> before = AuditRecorder.snapshot(note);
        if (request.comment() != null && !request.comment().isBlank()) {
            String body = CommentService.body(request.comment());
            commentRepository.save(CommentService.newComment(DiaryEntityType.NOTE, noteId,
                    userRepository.getReferenceById(currentUser.id()), body));
            auditRecorder.record(DiaryEntityType.NOTE, noteId, currentUser.id(), false,
                    AuditRecorder.COMMENT, null, body);
        }
        applyTransition(currentUser, note, NoteStatus.CLOSED);
        return toResponse(saveAudited(currentUser, note, before));
    }

    private AdditionalNote saveAudited(AuthenticatedUser currentUser, AdditionalNote note, Map<String, String> before) {
        AdditionalNote saved = noteRepository.saveAndFlush(note);
        auditRecorder.changes(DiaryEntityType.NOTE, saved.getId(), currentUser.id(),
                !saved.getStatus().isShared(), before, AuditRecorder.snapshot(saved));
        return saved;
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteNote(AuthenticatedUser currentUser, UUID noteId, Long version) {
        if (currentUser.role() != UserRole.RECRUIT) {
            throw new ForbiddenException("RECRUIT_ONLY", "Only recruits can delete additional notes.");
        }
        AdditionalNote note = noteRepository.findWithRelationsById(noteId)
                .orElseThrow(() -> new NotFoundException("NOTE_NOT_FOUND", "Note not found."));
        if (!note.getOwner().getId().equals(currentUser.id())) {
            throw new NotFoundException("NOTE_NOT_FOUND", "Note not found.");
        }
        if (note.getStatus() != NoteStatus.PRIVATE) {
            throw new ConflictException(
                    "DELETE_NOT_ALLOWED",
                    "Only private notes can be deleted."
            );
        }
        if (version == null || !version.equals(note.getVersion())) {
            throw new ConflictException(
                    "OPTIMISTIC_LOCK_CONFLICT",
                    "This note was modified by another session. Please reload and try again."
            );
        }
        childCleaner.deleteChildren(DiaryEntityType.NOTE, noteId);
        noteRepository.delete(note);
        noteRepository.flush();
    }

    private AdditionalNote loadOwnedMutableNote(AuthenticatedUser currentUser, UUID noteId, Long version) {
        if (currentUser.role() != UserRole.RECRUIT) {
            throw new ForbiddenException("RECRUIT_ONLY", "Only recruits can modify additional notes.");
        }
        AdditionalNote note = noteRepository.findWithRelationsById(noteId)
                .orElseThrow(() -> new NotFoundException("NOTE_NOT_FOUND", "Note not found."));
        if (!note.getOwner().getId().equals(currentUser.id())) {
            throw new NotFoundException("NOTE_NOT_FOUND", "Note not found.");
        }
        if (note.getStatus().isTerminal()) {
            throw new ConflictException(
                    "TERMINAL_STATE_IMMUTABLE",
                    "Closed notes cannot be modified."
            );
        }
        if (version == null || !version.equals(note.getVersion())) {
            throw new ConflictException(
                    "OPTIMISTIC_LOCK_CONFLICT",
                    "This note was modified by another session. Please reload and try again."
            );
        }
        return note;
    }

    private void applyContentUpdates(AdditionalNote note, UpdateAdditionalNoteRequest request) {
        if (request.entryDate() != null) {
            note.setEntryDate(request.entryDate());
        }
        if (request.title() != null) {
            String trimmed = request.title().trim();
            if (trimmed.isEmpty()) {
                throw new BadRequestException("INVALID_TITLE", "Note title cannot be blank.");
            }
            note.setTitle(trimmed);
        }
        if (request.content() != null) {
            String trimmed = request.content().trim();
            if (trimmed.isEmpty()) {
                throw new BadRequestException("INVALID_CONTENT", "Note content cannot be blank.");
            }
            note.setContent(trimmed);
        }
        if (request.tags() != null) {
            note.setTags(normalizeTags(request.tags()));
        }
    }

    private void applyTransition(AuthenticatedUser currentUser, AdditionalNote note, NoteStatus targetStatus) {
        NoteStatus currentStatus = note.getStatus();
        if (currentStatus == targetStatus || !currentStatus.canTransitionTo(targetStatus)) {
            throw new ConflictException(
                    "INVALID_STATE_TRANSITION",
                    "Cannot transition note from " + formatStatus(currentStatus)
                            + " to " + formatStatus(targetStatus) + "."
            );
        }
        if (!currentStatus.isShared() && targetStatus.isShared()) {
            User owner = note.getOwner();
            if (owner.getManager() != null) {
                entityManager.lock(owner.getManager(), LockModeType.PESSIMISTIC_READ);
            }
            entityManager.refresh(owner, LockModeType.PESSIMISTIC_WRITE);
            note.setDepartment(owner.getDepartment());
            note.setManager(owner.getManager());
        }
        note.setStatus(targetStatus);
    }

    private Set<String> normalizeTags(List<String> rawTags) {
        Set<String> normalized = new LinkedHashSet<>();
        if (rawTags == null) {
            return normalized;
        }
        for (String raw : rawTags) {
            if (raw == null) {
                continue;
            }
            String cleaned = raw.trim().toLowerCase(Locale.ROOT);
            if (cleaned.isEmpty()) {
                continue;
            }
            if (cleaned.length() > MAX_TAG_LENGTH) {
                throw new BadRequestException(
                        "INVALID_TAG",
                        "Each tag must be at most " + MAX_TAG_LENGTH + " characters."
                );
            }
            normalized.add(cleaned);
            if (normalized.size() > MAX_TAGS) {
                throw new BadRequestException(
                        "TOO_MANY_TAGS",
                        "A note can have at most " + MAX_TAGS + " unique tags."
                );
            }
        }
        return normalized;
    }

    private Specification<AdditionalNote> buildSpec(
            AuthenticatedUser currentUser,
            List<NoteStatus> statuses,
            String tag,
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
                predicates.add(cb.notEqual(root.get("status"), NoteStatus.PRIVATE));
                predicates.add(cb.equal(root.get("manager").get("id"), currentUser.id()));
            } else if (currentUser.role() == UserRole.ADMIN) {
                predicates.add(cb.notEqual(root.get("status"), NoteStatus.PRIVATE));
            } else {
                predicates.add(cb.disjunction());
            }

            if (statuses != null && !statuses.isEmpty()) {
                predicates.add(root.get("status").in(statuses));
            }
            if (tag != null && !tag.isBlank()) {
                String normalizedTag = tag.trim().toLowerCase(Locale.ROOT);
                predicates.add(cb.isMember(normalizedTag, root.get("tags")));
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
                    Join<AdditionalNote, User> ownerJoin = root.join("owner", JoinType.LEFT);
                    predicates.add(cb.or(
                            cb.like(cb.lower(root.get("title")), pattern, '\\'),
                            cb.like(cb.lower(root.get("content")), pattern, '\\'),
                            cb.like(cb.lower(ownerJoin.get("name")), pattern, '\\'),
                            cb.like(cb.lower(ownerJoin.get("email")), pattern, '\\')
                    ));
                } else {
                    predicates.add(cb.or(
                            cb.like(cb.lower(root.get("title")), pattern, '\\'),
                            cb.like(cb.lower(root.get("content")), pattern, '\\')
                    ));
                }
            }

            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    boolean canView(AuthenticatedUser currentUser, AdditionalNote note) {
        return switch (currentUser.role()) {
            case RECRUIT -> note.getOwner().getId().equals(currentUser.id());
            case MANAGER -> note.getStatus().isShared()
                    && note.getManager() != null
                    && note.getManager().getId().equals(currentUser.id());
            case ADMIN -> note.getStatus().isShared();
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

    private String formatStatus(NoteStatus status) {
        return switch (status) {
            case PRIVATE -> "Private";
            case SHARED_WITH_MANAGER -> "Shared";
            case CLOSED -> "Closed";
        };
    }

    private AdditionalNoteResponse toResponse(AdditionalNote note) {
        List<String> tags = note.getTags() != null ? new ArrayList<>(note.getTags()) : List.of();
        return new AdditionalNoteResponse(
                note.getId(),
                note.getOwner().getId(),
                note.getOwner().getName(),
                note.getOwner().getEmail(),
                note.getEntryDate(),
                note.getTitle(),
                note.getContent(),
                tags,
                note.getStatus(),
                note.getDepartment() != null ? note.getDepartment().getId() : null,
                note.getDepartment() != null ? note.getDepartment().getName() : null,
                note.getManager() != null ? note.getManager().getId() : null,
                note.getManager() != null ? note.getManager().getName() : null,
                note.getVersion(),
                note.getCreatedAt(),
                note.getUpdatedAt()
        );
    }
}
