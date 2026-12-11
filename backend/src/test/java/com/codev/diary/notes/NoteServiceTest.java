package com.codev.diary.notes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.codev.diary.common.InvalidRequestException;
import com.codev.diary.common.PageResponse;
import com.codev.diary.common.ResourceNotFoundException;
import com.codev.diary.security.AuthenticatedUser;
import com.codev.diary.security.Role;
import com.codev.diary.users.User;
import com.codev.diary.users.UserRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.test.util.ReflectionTestUtils;

class NoteServiceTest {

    private static final AuthenticatedUser ADMIN =
            new AuthenticatedUser(1L, "admin@test.local", "Ada Admin", Role.ADMIN, null);
    private static final AuthenticatedUser MANAGER =
            new AuthenticatedUser(2L, "manager@test.local", "Morgan Manager", Role.MANAGER, null);
    private static final AuthenticatedUser OTHER_MANAGER =
            new AuthenticatedUser(3L, "manager2@test.local", "Other Manager", Role.MANAGER, null);
    private static final AuthenticatedUser RECRUIT =
            new AuthenticatedUser(4L, "recruit@test.local", "Riley Recruit", Role.RECRUIT, 2L);
    private static final AuthenticatedUser OTHER_RECRUIT =
            new AuthenticatedUser(5L, "recruit2@test.local", "Sam Recruit", Role.RECRUIT, 3L);

    private NoteRepository noteRepository;
    private UserRepository userRepository;
    private NoteService noteService;

    @BeforeEach
    void setUp() {
        noteRepository = mock(NoteRepository.class);
        userRepository = mock(UserRepository.class);
        noteService = new NoteService(noteRepository, userRepository);
    }

    @Test
    void createAppliesDefaultsWhenEntryDateAndIsPrivateOmitted() {
        when(noteRepository.save(any(Note.class))).thenAnswer(inv -> {
            Note n = inv.getArgument(0);
            ReflectionTestUtils.setField(n, "id", 10L);
            return n;
        });

        NoteDto dto = noteService.create(RECRUIT, new CreateNoteRequest(null, "  Day 1  ", "Learned Spring", null));

        assertThat(dto.id()).isEqualTo(10L);
        assertThat(dto.authorId()).isEqualTo(RECRUIT.id());
        assertThat(dto.authorName()).isEqualTo(RECRUIT.fullName());
        assertThat(dto.entryDate()).isEqualTo(LocalDate.now());
        assertThat(dto.title()).isEqualTo("Day 1");
        assertThat(dto.body()).isEqualTo("Learned Spring");
        assertThat(dto.isPrivate()).isTrue();
    }

    @Test
    void createRespectsExplicitEntryDateAndSharedFlag() {
        LocalDate date = LocalDate.of(2026, 6, 1);
        when(noteRepository.save(any(Note.class))).thenAnswer(inv -> {
            Note n = inv.getArgument(0);
            ReflectionTestUtils.setField(n, "id", 11L);
            return n;
        });

        NoteDto dto = noteService.create(RECRUIT, new CreateNoteRequest(date, "Week 1", "Summary", false));

        assertThat(dto.entryDate()).isEqualTo(date);
        assertThat(dto.isPrivate()).isFalse();
    }

    @Test
    void getAllowsAuthorToReadOwnPrivateNote() {
        Note note = note(20L, RECRUIT.id(), true);
        when(noteRepository.findById(20L)).thenReturn(Optional.of(note));

        NoteDto dto = noteService.get(RECRUIT, 20L);

        assertThat(dto.id()).isEqualTo(20L);
        assertThat(dto.authorName()).isEqualTo(RECRUIT.fullName());
        assertThat(dto.isPrivate()).isTrue();
    }

    @Test
    void getAllowsAssignedManagerToReadSharedNote() {
        Note note = note(21L, RECRUIT.id(), false);
        User recruitUser = new User(RECRUIT.email(), "hash", RECRUIT.fullName(), Role.RECRUIT);
        ReflectionTestUtils.setField(recruitUser, "id", RECRUIT.id());
        when(noteRepository.findById(21L)).thenReturn(Optional.of(note));
        when(userRepository.existsByIdAndManagerId(RECRUIT.id(), MANAGER.id())).thenReturn(true);
        when(userRepository.findById(RECRUIT.id())).thenReturn(Optional.of(recruitUser));

        NoteDto dto = noteService.get(MANAGER, 21L);

        assertThat(dto.id()).isEqualTo(21L);
        assertThat(dto.authorName()).isEqualTo(RECRUIT.fullName());
    }

    @Test
    void getRejectsAssignedManagerOnPrivateNoteWith404() {
        Note note = note(22L, RECRUIT.id(), true);
        when(noteRepository.findById(22L)).thenReturn(Optional.of(note));

        assertThatThrownBy(() -> noteService.get(MANAGER, 22L)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void getRejectsAdminOnAnotherUsersPrivateAndSharedNotesWith404() {
        Note privateNote = note(23L, RECRUIT.id(), true);
        Note sharedNote = note(24L, RECRUIT.id(), false);
        when(noteRepository.findById(23L)).thenReturn(Optional.of(privateNote));
        when(noteRepository.findById(24L)).thenReturn(Optional.of(sharedNote));

        assertThatThrownBy(() -> noteService.get(ADMIN, 23L)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> noteService.get(ADMIN, 24L)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void getRejectsUnassignedManagerAndOtherRecruitOnSharedNoteWith404() {
        Note sharedNote = note(25L, RECRUIT.id(), false);
        when(noteRepository.findById(25L)).thenReturn(Optional.of(sharedNote));
        when(userRepository.existsByIdAndManagerId(RECRUIT.id(), OTHER_MANAGER.id())).thenReturn(false);

        assertThatThrownBy(() -> noteService.get(OTHER_MANAGER, 25L)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> noteService.get(OTHER_RECRUIT, 25L)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void updateByAuthorUpdatesProvidedFieldsAndPreservesOmittedOptionalFields() {
        LocalDate originalDate = LocalDate.of(2026, 5, 10);
        Note note = new Note(RECRUIT.id(), originalDate, "Old", "Old body", true);
        ReflectionTestUtils.setField(note, "id", 30L);
        when(noteRepository.findById(30L)).thenReturn(Optional.of(note));
        when(noteRepository.saveAndFlush(any(Note.class))).thenAnswer(inv -> inv.getArgument(0));

        NoteDto kept = noteService.update(RECRUIT, 30L, new UpdateNoteRequest(null, "  Updated  ", "New body", null));
        assertThat(kept.entryDate()).isEqualTo(originalDate);
        assertThat(kept.title()).isEqualTo("Updated");
        assertThat(kept.body()).isEqualTo("New body");
        assertThat(kept.isPrivate()).isTrue();

        LocalDate newDate = LocalDate.of(2026, 5, 12);
        NoteDto changed = noteService.update(RECRUIT, 30L, new UpdateNoteRequest(newDate, "Shared", "Now shared", false));
        assertThat(changed.entryDate()).isEqualTo(newDate);
        assertThat(changed.isPrivate()).isFalse();
    }

    @Test
    void updateAndDeleteRejectNonAuthorsWith404() {
        Note sharedNote = note(31L, RECRUIT.id(), false);
        when(noteRepository.findById(31L)).thenReturn(Optional.of(sharedNote));

        UpdateNoteRequest req = new UpdateNoteRequest(null, "Tamper", "Tamper", false);
        assertThatThrownBy(() -> noteService.update(MANAGER, 31L, req)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> noteService.update(ADMIN, 31L, req)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> noteService.delete(MANAGER, 31L)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> noteService.delete(ADMIN, 31L)).isInstanceOf(ResourceNotFoundException.class);
        verify(noteRepository, never()).delete(any(Note.class));
    }

    @Test
    void deleteByAuthorDeletesNote() {
        Note note = note(32L, RECRUIT.id(), true);
        when(noteRepository.findById(32L)).thenReturn(Optional.of(note));

        noteService.delete(RECRUIT, 32L);

        verify(noteRepository).delete(note);
    }

    @Test
    void listRejectsInvalidDateRangeAndUnsupportedSortField() {
        Pageable defaultPage = PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "entryDate"));
        assertThatThrownBy(() -> noteService.list(
                        RECRUIT, null, LocalDate.of(2026, 6, 10), LocalDate.of(2026, 6, 1), null, defaultPage))
                .isInstanceOf(InvalidRequestException.class);

        Pageable badSort = PageRequest.of(0, 20, Sort.by("unknownField"));
        assertThatThrownBy(() -> noteService.list(RECRUIT, null, null, null, null, badSort))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    @SuppressWarnings("unchecked")
    void listReturnsEmptyPageWithoutLoadingAuthorNames() {
        Pageable pageable = PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "entryDate"));
        Pageable expectedPageable = PageRequest.of(
                0, 20, Sort.by(Sort.Direction.DESC, "entryDate").and(Sort.by(Sort.Direction.DESC, "id")));
        when(noteRepository.findAll(any(Specification.class), eq(expectedPageable)))
                .thenReturn(Page.empty(expectedPageable));

        PageResponse<NoteDto> response = noteService.list(RECRUIT, null, null, null, null, pageable);

        assertThat(response.items()).isEmpty();
        assertThat(response.totalElements()).isZero();
        verify(userRepository, never()).findAllById(any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void listLoadsTeamIdsOnlyForManager() {
        Pageable pageable = PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "id"));
        Note note = note(40L, RECRUIT.id(), false);
        User recruitUser = new User(RECRUIT.email(), "hash", RECRUIT.fullName(), Role.RECRUIT);
        ReflectionTestUtils.setField(recruitUser, "id", RECRUIT.id());

        when(userRepository.findIdsByManagerId(MANAGER.id())).thenReturn(List.of(RECRUIT.id()));
        when(noteRepository.findAll(any(Specification.class), eq(pageable)))
                .thenReturn(new PageImpl<>(List.of(note), pageable, 1));
        when(userRepository.findAllById(any())).thenReturn(List.of(recruitUser));

        PageResponse<NoteDto> response = noteService.list(MANAGER, null, null, null, "  ", pageable);

        assertThat(response.items()).hasSize(1);
        assertThat(response.items().getFirst().authorName()).isEqualTo(RECRUIT.fullName());
        verify(userRepository).findIdsByManagerId(MANAGER.id());
    }

    @Test
    void escapeLikeEscapesWildcards() {
        assertThat(NoteSpecifications.escapeLike("100%_done\\ok")).isEqualTo("100\\%\\_done\\\\ok");
    }

    private static Note note(Long id, Long authorId, boolean isPrivate) {
        Note note = new Note(authorId, LocalDate.of(2026, 6, 1), "Title", "Body", isPrivate);
        ReflectionTestUtils.setField(note, "id", id);
        return note;
    }
}
