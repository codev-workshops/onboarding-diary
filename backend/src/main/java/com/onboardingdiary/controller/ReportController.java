package com.onboardingdiary.controller;

import com.onboardingdiary.domain.ReportType;
import com.onboardingdiary.exception.BadRequestException;
import com.onboardingdiary.security.AuthenticatedUser;
import com.onboardingdiary.service.ReportService;
import java.time.LocalDate;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/reports")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('RECRUIT', 'MANAGER', 'ADMIN')")
public class ReportController {

    private final ReportService reportService;

    @GetMapping(value = "/export", produces = "text/csv; charset=UTF-8")
    public ResponseEntity<byte[]> exportReport(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestParam(name = "type") ReportType type,
            @RequestParam(name = "format", defaultValue = "CSV") String format,
            @RequestParam(name = "date_from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(name = "date_to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(name = "recruit_id", required = false) UUID recruitId,
            @RequestParam(name = "include_notes", defaultValue = "false") boolean includeNotes,
            @RequestParam(name = "include_drafts", defaultValue = "false") boolean includeDrafts
    ) {
        if (!"CSV".equalsIgnoreCase(format)) {
            throw new BadRequestException("UNSUPPORTED_FORMAT", "Only CSV reports are supported.");
        }
        byte[] csv = reportService.exportReport(currentUser, type, from, to, recruitId, includeNotes, includeDrafts);
        String filename = "onboarding-" + type.name().toLowerCase(Locale.ROOT) + "-"
                + (from != null ? from : "start") + "-to-" + (to != null ? to : "today") + ".csv";
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType("text/csv; charset=UTF-8"));
        headers.setContentDisposition(ContentDisposition.attachment().filename(filename).build());
        return new ResponseEntity<>(csv, headers, HttpStatus.OK);
    }
}
