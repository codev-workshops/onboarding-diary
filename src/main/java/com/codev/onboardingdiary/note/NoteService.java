package com.codev.onboardingdiary.note;

import static com.codev.onboardingdiary.entry.EntrySpecs.dateBetween;
import static com.codev.onboardingdiary.entry.EntrySpecs.eq;
import static com.codev.onboardingdiary.entry.EntrySpecs.recruit;
import static com.codev.onboardingdiary.entry.EntrySpecs.tag;
import static com.codev.onboardingdiary.entry.EntrySpecs.text;

import com.codev.onboardingdiary.common.ApiException;
import com.codev.onboardingdiary.common.DateRange;
import com.codev.onboardingdiary.common.FieldErrors;
import com.codev.onboardingdiary.common.PageResponse;
import com.codev.onboardingdiary.common.Paging;
import com.codev.onboardingdiary.common.TagUtils;
import com.codev.onboardingdiary.entry.EntryRules;
import com.codev.onboardingdiary.observability.AppMetrics;
import com.codev.onboardingdiary.security.AccessPolicy;
import com.codev.onboardingdiary.security.AppUserDetails;
import com.codev.onboardingdiary.user.User;
import java.time.LocalDate;
import java.util.Map;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NoteService {

    private static final Map<String, String> SORTS = Map.of("noteDate", "noteDate", "title", "title",
            "createdAt", "createdAt");
    private static final Sort DEFAULT_SORT = Sort.by(Sort.Order.desc("noteDate"), Sort.Order.desc("createdAt"),
            Sort.Order.desc("id"));

    private final GeneralNoteRepository notes;
    private final AccessPolicy access;
    private final EntryRules rules;
    private final AppMetrics metrics;

    public NoteService(GeneralNoteRepository notes, AccessPolicy access, EntryRules rules, AppMetrics metrics) {
        this.notes = notes;
        this.access = access;
        this.rules = rules;
        this.metrics = metrics;
    }

    @Transactional(readOnly = true)
    public PageResponse<NoteResponse> list(AppUserDetails caller, Long recruitId, LocalDate from, LocalDate to,
                                           Boolean pinned, String tagFilter, String q, Integer page, Integer size,
                                           String sort) {
        DateRange.ofOptional(from, to);
        DateRange.checkQuery(q);
        User owner = access.resolveListRecruit(caller, recruitId);
        Specification<GeneralNote> spec = Specification.<GeneralNote>where(recruit(owner.getId()))
                .and(dateBetween("noteDate", from, to))
                .and(eq("pinned", pinned))
                .and(tag(tagFilter))
                .and(text(q, "title", "content"));
        Sort pinnedFirst = Sort.by(Sort.Order.desc("pinned"));
        Pageable requested = Paging.of(page, size, sort, SORTS, DEFAULT_SORT);
        Pageable pageable = PageRequest.of(requested.getPageNumber(), requested.getPageSize(),
                pinnedFirst.and(requested.getSort()));
        return PageResponse.of(notes.findAll(spec, pageable), NoteResponse::of);
    }

    @Transactional(readOnly = true)
    public NoteResponse get(AppUserDetails caller, Long id) {
        GeneralNote note = find(id);
        access.checkRead(caller, note.getRecruit());
        return NoteResponse.of(note);
    }

    @Transactional
    public NoteResponse create(AppUserDetails caller, NoteRequest req) {
        User owner = access.requireOwnRecruit(caller);
        GeneralNote note = new GeneralNote();
        note.setRecruit(owner);
        apply(note, req);
        NoteResponse created = NoteResponse.of(notes.save(note));
        metrics.entryCreated(AppMetrics.EntryType.NOTE);
        return created;
    }

    @Transactional
    public NoteResponse update(AppUserDetails caller, Long id, NoteRequest req) {
        GeneralNote note = find(id);
        access.checkWriteEntry(caller, note.getRecruit());
        note.checkVersion(req.version());
        apply(note, req);
        notes.flush();
        return NoteResponse.of(note);
    }

    @Transactional
    public void delete(AppUserDetails caller, Long id) {
        GeneralNote note = find(id);
        access.checkWriteEntry(caller, note.getRecruit());
        notes.delete(note);
    }

    private void apply(GeneralNote note, NoteRequest req) {
        FieldErrors errors = new FieldErrors();
        rules.notInFuture(errors, "noteDate", req.noteDate());
        errors.throwIfAny();
        note.setTitle(req.title());
        note.setContent(req.content());
        note.setNoteDate(req.noteDate());
        note.setPinned(Boolean.TRUE.equals(req.pinned()));
        note.setTags(TagUtils.normalize(req.tags()));
    }

    private GeneralNote find(Long id) {
        return notes.findById(id).orElseThrow(() -> ApiException.notFound("Note not found"));
    }
}
