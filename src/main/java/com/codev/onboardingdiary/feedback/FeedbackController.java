package com.codev.onboardingdiary.feedback;

import com.codev.onboardingdiary.common.PageResponse;
import com.codev.onboardingdiary.security.CurrentUser;
import jakarta.validation.Valid;
import java.net.URI;
import java.time.LocalDate;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/feedback")
public class FeedbackController {

    private final FeedbackService service;

    public FeedbackController(FeedbackService service) {
        this.service = service;
    }

    @GetMapping
    public PageResponse<FeedbackResponse> list(@RequestParam(required = false) Long recruitId,
                                           @RequestParam(required = false) LocalDate from,
                                           @RequestParam(required = false) LocalDate to,
                                           @RequestParam(required = false) FeedbackSource source,
                                           @RequestParam(required = false) FeedbackSentiment sentiment,
                                           @RequestParam(required = false) Long authorId,
                                           @RequestParam(required = false) String tag,
                                           @RequestParam(required = false) String q,
                                           @RequestParam(required = false) Integer page,
                                           @RequestParam(required = false) Integer size,
                                           @RequestParam(required = false) String sort) {
        return service.list(CurrentUser.get(), recruitId, from, to, source, sentiment, authorId, tag, q, page, size,
                sort);
    }

    @GetMapping("/{id}")
    public FeedbackResponse get(@PathVariable Long id) {
        return service.get(CurrentUser.get(), id);
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('NEW_RECRUIT', 'MANAGER')")
    public ResponseEntity<FeedbackResponse> create(@Valid @RequestBody FeedbackRequest req) {
        FeedbackResponse created = service.create(CurrentUser.get(), req);
        return ResponseEntity.created(URI.create("/api/feedback/" + created.id())).body(created);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('NEW_RECRUIT', 'MANAGER')")
    public FeedbackResponse update(@PathVariable Long id, @Valid @RequestBody FeedbackRequest req) {
        return service.update(CurrentUser.get(), id, req);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('NEW_RECRUIT', 'MANAGER')")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.delete(CurrentUser.get(), id);
        return ResponseEntity.noContent().build();
    }
}
