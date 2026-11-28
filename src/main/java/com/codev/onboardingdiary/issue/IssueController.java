package com.codev.onboardingdiary.issue;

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
@RequestMapping("/api/issues")
public class IssueController {

    private final IssueService service;

    public IssueController(IssueService service) {
        this.service = service;
    }

    @GetMapping
    public PageResponse<IssueResponse> list(@RequestParam(required = false) Long recruitId,
                                           @RequestParam(required = false) LocalDate from,
                                           @RequestParam(required = false) LocalDate to,
                                           @RequestParam(required = false) IssueStatus status,
                                           @RequestParam(required = false) IssueSeverity severity,
                                           @RequestParam(required = false) IssueCategory category,
                                           @RequestParam(required = false) String tag,
                                           @RequestParam(required = false) String q,
                                           @RequestParam(required = false) Boolean openFirst,
                                           @RequestParam(required = false) Integer page,
                                           @RequestParam(required = false) Integer size,
                                           @RequestParam(required = false) String sort) {
        return service.list(CurrentUser.get(), recruitId, from, to, status, severity, category, tag, q, openFirst, page,
                size, sort);
    }

    @GetMapping("/{id}")
    public IssueResponse get(@PathVariable Long id) {
        return service.get(CurrentUser.get(), id);
    }

    @PostMapping
    @PreAuthorize("hasRole('NEW_RECRUIT')")
    public ResponseEntity<IssueResponse> create(@Valid @RequestBody IssueRequest req) {
        IssueResponse created = service.create(CurrentUser.get(), req);
        return ResponseEntity.created(URI.create("/api/issues/" + created.id())).body(created);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('NEW_RECRUIT')")
    public IssueResponse update(@PathVariable Long id, @Valid @RequestBody IssueRequest req) {
        return service.update(CurrentUser.get(), id, req);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('NEW_RECRUIT')")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.delete(CurrentUser.get(), id);
        return ResponseEntity.noContent().build();
    }
}
