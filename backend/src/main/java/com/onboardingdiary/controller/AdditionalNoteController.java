package com.onboardingdiary.controller;

import com.onboardingdiary.domain.NoteStatus;
import com.onboardingdiary.domain.TagMatchMode;
import com.onboardingdiary.dto.AcknowledgeRequest;
import com.onboardingdiary.dto.AdditionalNoteResponse;
import com.onboardingdiary.dto.CreateAdditionalNoteRequest;
import com.onboardingdiary.dto.PageResponse;
import com.onboardingdiary.dto.UpdateAdditionalNoteRequest;
import com.onboardingdiary.security.AuthenticatedUser;
import com.onboardingdiary.service.AdditionalNoteService;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/notes")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('RECRUIT', 'MANAGER', 'ADMIN')")
public class AdditionalNoteController {

    private final AdditionalNoteService noteService;

    @GetMapping
    public PageResponse<AdditionalNoteResponse> listNotes(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestParam(name = "status", required = false) List<NoteStatus> statuses,
            @RequestParam(name = "tag", required = false) String tag,
            @RequestParam(name = "tags", required = false) List<String> tags,
            @RequestParam(name = "tag_match", required = false) TagMatchMode tagMatch,
            @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(name = "recruit_id", required = false) UUID recruitId,
            @RequestParam(name = "department_id", required = false) UUID departmentId,
            @RequestParam(name = "q", required = false) String query,
            @PageableDefault(size = 20) Pageable pageable
    ) {
        return noteService.listNotes(
                currentUser, statuses, tag, tags, tagMatch, from, to, recruitId, departmentId, query, pageable
        );
    }

    @GetMapping(value = "/export.csv", produces = "text/csv; charset=UTF-8")
    public ResponseEntity<byte[]> exportNotesCsv(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestParam(name = "status", required = false) List<NoteStatus> statuses,
            @RequestParam(name = "tag", required = false) String tag,
            @RequestParam(name = "tags", required = false) List<String> tags,
            @RequestParam(name = "tag_match", required = false) TagMatchMode tagMatch,
            @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(name = "recruit_id", required = false) UUID recruitId,
            @RequestParam(name = "department_id", required = false) UUID departmentId,
            @RequestParam(name = "q", required = false) String query
    ) {
        byte[] csv = noteService.exportNotesCsv(
                currentUser, statuses, tag, tags, tagMatch, from, to, recruitId, departmentId, query
        );
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType("text/csv; charset=UTF-8"));
        headers.setContentDisposition(ContentDisposition.attachment().filename("onboarding-notes.csv").build());
        return new ResponseEntity<>(csv, headers, HttpStatus.OK);
    }

    @GetMapping("/{id}")
    public AdditionalNoteResponse getNote(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable("id") UUID id
    ) {
        return noteService.getNote(currentUser, id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('RECRUIT')")
    public AdditionalNoteResponse createNote(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Valid @RequestBody CreateAdditionalNoteRequest request
    ) {
        return noteService.createNote(currentUser, request);
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasRole('RECRUIT')")
    public AdditionalNoteResponse updateNote(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable("id") UUID id,
            @Valid @RequestBody UpdateAdditionalNoteRequest request
    ) {
        return noteService.updateNote(currentUser, id, request);
    }

    @PostMapping("/{id}/share")
    @PreAuthorize("hasRole('RECRUIT')")
    public AdditionalNoteResponse shareNote(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable("id") UUID id,
            @Valid @RequestBody UpdateAdditionalNoteRequest request
    ) {
        return noteService.shareNote(currentUser, id, request);
    }

    @PostMapping("/{id}/close")
    @PreAuthorize("hasRole('RECRUIT')")
    public AdditionalNoteResponse closeNote(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable("id") UUID id,
            @Valid @RequestBody UpdateAdditionalNoteRequest request
    ) {
        return noteService.closeNote(currentUser, id, request);
    }

    @PostMapping("/{id}/acknowledge")
    @PreAuthorize("hasRole('MANAGER')")
    public AdditionalNoteResponse acknowledgeNote(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable("id") UUID id,
            @Valid @RequestBody AcknowledgeRequest request
    ) {
        return noteService.acknowledgeNote(currentUser, id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('RECRUIT')")
    public void deleteNote(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable("id") UUID id,
            @RequestParam(name = "version") Long version
    ) {
        noteService.deleteNote(currentUser, id, version);
    }
}
