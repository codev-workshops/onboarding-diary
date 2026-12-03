package com.onboardingdiary.controller;

import com.onboardingdiary.domain.FeedbackStatus;
import com.onboardingdiary.domain.FeedbackType;
import com.onboardingdiary.dto.AcknowledgeRequest;
import com.onboardingdiary.dto.CreateFeedbackRequest;
import com.onboardingdiary.dto.FeedbackResponse;
import com.onboardingdiary.dto.PageResponse;
import com.onboardingdiary.dto.UpdateFeedbackRequest;
import com.onboardingdiary.dto.VersionActionRequest;
import com.onboardingdiary.security.AuthenticatedUser;
import com.onboardingdiary.service.FeedbackService;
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
@RequestMapping("/api/feedback")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('RECRUIT', 'MANAGER', 'ADMIN')")
public class FeedbackController {

    private final FeedbackService feedbackService;

    @GetMapping
    public PageResponse<FeedbackResponse> listFeedback(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestParam(name = "status", required = false) List<FeedbackStatus> statuses,
            @RequestParam(name = "type", required = false) List<FeedbackType> types,
            @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(name = "recruit_id", required = false) UUID recruitId,
            @RequestParam(name = "department_id", required = false) UUID departmentId,
            @RequestParam(name = "q", required = false) String query,
            @PageableDefault(size = 20) Pageable pageable
    ) {
        return feedbackService.listFeedback(
                currentUser, statuses, types, from, to, recruitId, departmentId, query, pageable
        );
    }

    @GetMapping(value = "/export.csv", produces = "text/csv; charset=UTF-8")
    public ResponseEntity<byte[]> exportFeedbackCsv(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestParam(name = "status", required = false) List<FeedbackStatus> statuses,
            @RequestParam(name = "type", required = false) List<FeedbackType> types,
            @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(name = "recruit_id", required = false) UUID recruitId,
            @RequestParam(name = "department_id", required = false) UUID departmentId,
            @RequestParam(name = "q", required = false) String query
    ) {
        byte[] csv = feedbackService.exportFeedbackCsv(
                currentUser, statuses, types, from, to, recruitId, departmentId, query
        );
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType("text/csv; charset=UTF-8"));
        headers.setContentDisposition(ContentDisposition.attachment().filename("onboarding-feedback.csv").build());
        return new ResponseEntity<>(csv, headers, HttpStatus.OK);
    }

    @GetMapping("/{id}")
    public FeedbackResponse getFeedback(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable("id") UUID id
    ) {
        return feedbackService.getFeedback(currentUser, id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('RECRUIT')")
    public FeedbackResponse createFeedback(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Valid @RequestBody CreateFeedbackRequest request
    ) {
        return feedbackService.createFeedback(currentUser, request);
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasRole('RECRUIT')")
    public FeedbackResponse updateFeedback(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable("id") UUID id,
            @Valid @RequestBody UpdateFeedbackRequest request
    ) {
        return feedbackService.updateFeedback(currentUser, id, request);
    }

    @PostMapping("/{id}/close")
    @PreAuthorize("hasRole('RECRUIT')")
    public FeedbackResponse closeFeedback(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable("id") UUID id,
            @Valid @RequestBody VersionActionRequest request
    ) {
        return feedbackService.closeFeedback(currentUser, id, request);
    }

    @PostMapping("/{id}/acknowledge")
    @PreAuthorize("hasRole('MANAGER')")
    public FeedbackResponse acknowledgeFeedback(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable("id") UUID id,
            @Valid @RequestBody AcknowledgeRequest request
    ) {
        return feedbackService.acknowledgeFeedback(currentUser, id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('RECRUIT')")
    public void deleteFeedback(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable("id") UUID id
    ) {
        feedbackService.deleteFeedback(currentUser, id);
    }
}
