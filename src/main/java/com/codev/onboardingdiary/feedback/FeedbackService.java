package com.codev.onboardingdiary.feedback;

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
import com.codev.onboardingdiary.user.Role;
import com.codev.onboardingdiary.user.User;
import com.codev.onboardingdiary.user.UserRepository;
import java.time.LocalDate;
import java.util.Map;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class FeedbackService {

    private static final Map<String, String> SORTS = Map.of("feedbackDate", "feedbackDate", "source", "source",
            "sentiment", "sentiment", "createdAt", "createdAt");
    private static final Sort DEFAULT_SORT = Sort.by(Sort.Order.desc("feedbackDate"), Sort.Order.desc("createdAt"),
            Sort.Order.desc("id"));

    private final FeedbackNoteRepository feedback;
    private final UserRepository users;
    private final AccessPolicy access;
    private final EntryRules rules;
    private final AppMetrics metrics;

    public FeedbackService(FeedbackNoteRepository feedback, UserRepository users, AccessPolicy access,
                           EntryRules rules, AppMetrics metrics) {
        this.feedback = feedback;
        this.users = users;
        this.access = access;
        this.rules = rules;
        this.metrics = metrics;
    }

    @Transactional(readOnly = true)
    public PageResponse<FeedbackResponse> list(AppUserDetails caller, Long recruitId, LocalDate from, LocalDate to,
                                               FeedbackSource source, FeedbackSentiment sentiment, Long authorId,
                                               String tagFilter, String q, Integer page, Integer size, String sort) {
        DateRange.ofOptional(from, to);
        DateRange.checkQuery(q);
        User owner = access.resolveListRecruit(caller, recruitId);
        Specification<FeedbackNote> spec = Specification.<FeedbackNote>where(recruit(owner.getId()))
                .and(dateBetween("feedbackDate", from, to))
                .and(eq("source", source))
                .and(eq("sentiment", sentiment))
                .and(authorId == null ? null : (root, query, cb) -> cb.equal(root.get("author").get("id"), authorId))
                .and(tag(tagFilter))
                .and(text(q, "content", "givenBy"));
        return PageResponse.of(feedback.findAll(spec, Paging.of(page, size, sort, SORTS, DEFAULT_SORT)),
                f -> FeedbackResponse.of(f, access.canModifyFeedback(caller, f)));
    }

    @Transactional(readOnly = true)
    public FeedbackResponse get(AppUserDetails caller, Long id) {
        FeedbackNote note = find(id);
        access.checkRead(caller, note.getRecruit());
        return FeedbackResponse.of(note, access.canModifyFeedback(caller, note));
    }

    @Transactional
    public FeedbackResponse create(AppUserDetails caller, FeedbackRequest req) {
        User recruit;
        if (caller.is(Role.MANAGER)) {
            if (req.recruitId() == null) {
                throw ApiException.invalidField("recruitId", "is required");
            }
            recruit = users.findById(req.recruitId()).filter(User::isRecruit)
                    .orElseThrow(() -> ApiException.notFound("Recruit not found"));
        } else {
            recruit = users.findById(caller.getId()).orElseThrow(() -> ApiException.notFound("Recruit not found"));
        }
        if (!access.canCreateFeedback(caller, recruit)) {
            throw ApiException.forbidden("You cannot add feedback to this recruit's diary");
        }
        FeedbackNote note = new FeedbackNote();
        note.setRecruit(recruit);
        note.setAuthor(users.getReferenceById(caller.getId()));
        apply(caller, note, req);
        feedback.save(note);
        metrics.entryCreated(AppMetrics.EntryType.FEEDBACK);
        return FeedbackResponse.of(feedback.findById(note.getId()).orElseThrow(), true);
    }

    @Transactional
    public FeedbackResponse update(AppUserDetails caller, Long id, FeedbackRequest req) {
        FeedbackNote note = find(id);
        checkModify(caller, note);
        note.checkVersion(req.version());
        apply(caller, note, req);
        feedback.flush();
        return FeedbackResponse.of(note, true);
    }

    @Transactional
    public void delete(AppUserDetails caller, Long id) {
        FeedbackNote note = find(id);
        checkModify(caller, note);
        feedback.delete(note);
    }

    private void checkModify(AppUserDetails caller, FeedbackNote note) {
        if (!access.canModifyFeedback(caller, note)) {
            throw ApiException.forbidden("Only the author of this feedback note can change it");
        }
    }

    private void apply(AppUserDetails caller, FeedbackNote note, FeedbackRequest req) {
        FieldErrors errors = new FieldErrors();
        rules.notInFuture(errors, "feedbackDate", req.feedbackDate());
        boolean manager = caller.is(Role.MANAGER);
        if (!manager && req.source() == null) {
            errors.add("source", "is required");
        }
        errors.throwIfAny();
        note.setFeedbackDate(req.feedbackDate());
        note.setSource(manager ? FeedbackSource.MANAGER : req.source());
        note.setGivenBy(req.givenBy());
        note.setSentiment(req.sentiment() == null ? FeedbackSentiment.NEUTRAL : req.sentiment());
        note.setContent(req.content());
        note.setTags(TagUtils.normalize(req.tags()));
    }

    private FeedbackNote find(Long id) {
        return feedback.findById(id).orElseThrow(() -> ApiException.notFound("Feedback note not found"));
    }
}
