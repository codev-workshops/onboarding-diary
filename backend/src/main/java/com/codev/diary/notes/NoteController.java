package com.codev.diary.notes;

import com.codev.diary.common.PageResponse;
import com.codev.diary.security.AuthenticatedUser;
import com.codev.diary.security.CurrentUser;
import com.codev.diary.security.RoleExpressions;
import jakarta.validation.Valid;
import java.time.LocalDate;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** CRUD and search endpoints for personal and shared diary notes (G9). */
@RestController
@RequestMapping("/api/v1/notes")
public class NoteController {

    private final NoteService noteService;

    public NoteController(NoteService noteService) {
        this.noteService = noteService;
    }

    @GetMapping
    @PreAuthorize(RoleExpressions.ANY_ROLE)
    public PageResponse<NoteDto> list(
            @CurrentUser AuthenticatedUser caller,
            @RequestParam(required = false) Long authorId,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) String q,
            @PageableDefault(size = 20, sort = "entryDate", direction = Sort.Direction.DESC) Pageable pageable) {
        return noteService.list(caller, authorId, from, to, q, pageable);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(RoleExpressions.ANY_ROLE)
    public NoteDto create(@CurrentUser AuthenticatedUser caller, @Valid @RequestBody CreateNoteRequest request) {
        return noteService.create(caller, request);
    }

    @GetMapping("/{id}")
    @PreAuthorize(RoleExpressions.ANY_ROLE)
    public NoteDto get(@CurrentUser AuthenticatedUser caller, @PathVariable Long id) {
        return noteService.get(caller, id);
    }

    @PutMapping("/{id}")
    @PreAuthorize(RoleExpressions.ANY_ROLE)
    public NoteDto update(
            @CurrentUser AuthenticatedUser caller,
            @PathVariable Long id,
            @Valid @RequestBody UpdateNoteRequest request) {
        return noteService.update(caller, id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize(RoleExpressions.ANY_ROLE)
    public void delete(@CurrentUser AuthenticatedUser caller, @PathVariable Long id) {
        noteService.delete(caller, id);
    }
}
