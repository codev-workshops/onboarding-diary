package com.codev.diary.notes;

import com.codev.diary.common.InvalidRequestException;
import com.codev.diary.common.PageResponse;
import com.codev.diary.common.ResourceNotFoundException;
import com.codev.diary.security.AuthenticatedUser;
import com.codev.diary.users.User;
import com.codev.diary.users.UserRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Business logic and strict G9/G17 privacy enforcement for diary notes. */
@Service
public class NoteService {

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of("entryDate", "createdAt", "updatedAt", "title", "id");

    private final NoteRepository noteRepository;
    private final UserRepository userRepository;

    public NoteService(NoteRepository noteRepository, UserRepository userRepository) {
        this.noteRepository = noteRepository;
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public PageResponse<NoteDto> list(
            AuthenticatedUser caller, Long authorId, LocalDate from, LocalDate to, String q, Pageable pageable) {
        if (from != null && to != null && from.isAfter(to)) {
            throw InvalidRequestException.forField("from", "'from' date must not be after 'to' date.");
        }
        validateSort(pageable.getSort());

        List<Long> teamRecruitIds = caller.isManager() ? userRepository.findIdsByManagerId(caller.id()) : List.of();
        Specification<Note> spec = NoteSpecifications.filter(caller.id(), teamRecruitIds, authorId, from, to, q);

        Page<Note> page = noteRepository.findAll(spec, withDeterministicTieBreaker(pageable));
        Map<Long, String> authorNames = loadAuthorNames(page.getContent());
        return PageResponse.from(page, note -> toDto(note, authorNames.getOrDefault(note.getAuthorId(), "")));
    }

    @Transactional
    public NoteDto create(AuthenticatedUser caller, CreateNoteRequest request) {
        LocalDate entryDate = request.entryDate() != null ? request.entryDate() : LocalDate.now();
        boolean isPrivate = request.isPrivate() != null ? request.isPrivate() : true;
        Note note = new Note(caller.id(), entryDate, request.title().trim(), request.body(), isPrivate);
        Note saved = noteRepository.save(note);
        return toDto(saved, caller.fullName());
    }

    @Transactional(readOnly = true)
    public NoteDto get(AuthenticatedUser caller, Long id) {
        Note note = findOrNotFound(id);
        if (!canRead(caller, note)) {
            throw ResourceNotFoundException.of("Note", id);
        }
        String authorName = note.getAuthorId().equals(caller.id())
                ? caller.fullName()
                : userRepository.findById(note.getAuthorId()).map(User::getFullName).orElse("");
        return toDto(note, authorName);
    }

    @Transactional
    public NoteDto update(AuthenticatedUser caller, Long id, UpdateNoteRequest request) {
        Note note = requireOwned(caller, id);
        if (request.entryDate() != null) {
            note.setEntryDate(request.entryDate());
        }
        note.setTitle(request.title().trim());
        note.setBody(request.body());
        if (request.isPrivate() != null) {
            note.setPrivate(request.isPrivate());
        }
        Note saved = noteRepository.saveAndFlush(note);
        return toDto(saved, caller.fullName());
    }

    @Transactional
    public void delete(AuthenticatedUser caller, Long id) {
        Note note = requireOwned(caller, id);
        noteRepository.delete(note);
    }

    private boolean canRead(AuthenticatedUser caller, Note note) {
        if (note.getAuthorId().equals(caller.id())) {
            return true;
        }
        return !note.isPrivate()
                && caller.isManager()
                && userRepository.existsByIdAndManagerId(note.getAuthorId(), caller.id());
    }

    private Note requireOwned(AuthenticatedUser caller, Long id) {
        Note note = findOrNotFound(id);
        if (!note.getAuthorId().equals(caller.id())) {
            throw ResourceNotFoundException.of("Note", id);
        }
        return note;
    }

    private Note findOrNotFound(Long id) {
        return noteRepository.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Note", id));
    }

    private Map<Long, String> loadAuthorNames(List<Note> notes) {
        Set<Long> authorIds = notes.stream().map(Note::getAuthorId).collect(Collectors.toSet());
        if (authorIds.isEmpty()) {
            return Map.of();
        }
        return userRepository.findAllById(authorIds).stream()
                .collect(Collectors.toMap(User::getId, User::getFullName));
    }

    private static Pageable withDeterministicTieBreaker(Pageable pageable) {
        if (pageable.isUnpaged() || pageable.getSort().getOrderFor("id") != null) {
            return pageable;
        }
        Sort stableSort = pageable.getSort().and(Sort.by(Sort.Direction.DESC, "id"));
        return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), stableSort);
    }

    private static void validateSort(Sort sort) {
        for (Sort.Order order : sort) {
            if (!ALLOWED_SORT_FIELDS.contains(order.getProperty())) {
                throw InvalidRequestException.forField("sort", "Unsupported sort field: " + order.getProperty());
            }
        }
    }

    private static NoteDto toDto(Note note, String authorName) {
        return new NoteDto(
                note.getId(),
                note.getAuthorId(),
                authorName,
                note.getEntryDate(),
                note.getTitle(),
                note.getBody(),
                note.isPrivate(),
                note.getCreatedAt(),
                note.getUpdatedAt());
    }
}
