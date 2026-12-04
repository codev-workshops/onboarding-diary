package com.onboardingdiary.controller;

import com.onboardingdiary.domain.ReportType;
import com.onboardingdiary.dto.ManagementReportDtos.FeedbackThemesResponse;
import com.onboardingdiary.dto.ManagementReportDtos.OpenRisksResponse;
import com.onboardingdiary.dto.ManagementReportDtos.RecruitProgressSummaryResponse;
import com.onboardingdiary.dto.ManagementReportDtos.TeamRollupResponse;
import com.onboardingdiary.exception.BadRequestException;
import com.onboardingdiary.security.AuthenticatedUser;
import com.onboardingdiary.service.ManagementReportService;
import com.onboardingdiary.service.ProgressAggregator;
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
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/reports")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('RECRUIT', 'MANAGER', 'ADMIN')")
public class ReportController {

    private final ReportService reportService;
    private final ProgressAggregator progressAggregator;
    private final ManagementReportService managementReportService;

    @GetMapping("/recruit-progress/{recruitId}")
    public RecruitProgressSummaryResponse getRecruitProgress(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable UUID recruitId,
            @RequestParam(name = "date_from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(name = "date_to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to
    ) {
        return progressAggregator.forRecruit(currentUser, recruitId, from, to);
    }

    @GetMapping("/team-rollup")
    public TeamRollupResponse getTeamRollup(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestParam(name = "recruit_id", required = false) UUID recruitId,
            @RequestParam(name = "manager_id", required = false) UUID managerId,
            @RequestParam(name = "department_id", required = false) UUID departmentId,
            @RequestParam(name = "date_from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(name = "date_to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to
    ) {
        return managementReportService.getTeamRollup(currentUser, recruitId, managerId, departmentId, from, to);
    }

    @GetMapping("/open-risks")
    public OpenRisksResponse getOpenRisks(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestParam(name = "recruit_id", required = false) UUID recruitId,
            @RequestParam(name = "manager_id", required = false) UUID managerId,
            @RequestParam(name = "department_id", required = false) UUID departmentId,
            @RequestParam(name = "date_from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(name = "date_to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to
    ) {
        return managementReportService.getOpenRisks(currentUser, recruitId, managerId, departmentId, from, to);
    }

    @GetMapping("/feedback-themes")
    public FeedbackThemesResponse getFeedbackThemes(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestParam(name = "recruit_id", required = false) UUID recruitId,
            @RequestParam(name = "manager_id", required = false) UUID managerId,
            @RequestParam(name = "department_id", required = false) UUID departmentId,
            @RequestParam(name = "date_from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(name = "date_to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to
    ) {
        return managementReportService.getFeedbackThemes(currentUser, recruitId, managerId, departmentId, from, to);
    }

    @GetMapping(value = "/export", produces = "text/csv; charset=UTF-8")
    public ResponseEntity<byte[]> exportReport(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestParam(name = "type") ReportType type,
            @RequestParam(name = "format", defaultValue = "CSV") String format,
            @RequestParam(name = "date_from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(name = "date_to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(name = "recruit_id", required = false) UUID recruitId,
            @RequestParam(name = "manager_id", required = false) UUID managerId,
            @RequestParam(name = "department_id", required = false) UUID departmentId,
            @RequestParam(name = "include_notes", defaultValue = "false") boolean includeNotes,
            @RequestParam(name = "include_drafts", defaultValue = "false") boolean includeDrafts
    ) {
        if (!"CSV".equalsIgnoreCase(format)) {
            throw new BadRequestException("UNSUPPORTED_FORMAT", "Only CSV reports are supported.");
        }
        byte[] csv = reportService.exportReport(
                currentUser, type, from, to, recruitId, managerId, departmentId, includeNotes, includeDrafts
        );
        String filename = "onboarding-" + type.name().toLowerCase(Locale.ROOT) + "-"
                + (from != null ? from : "start") + "-to-" + (to != null ? to : "today") + ".csv";
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType("text/csv; charset=UTF-8"));
        headers.setContentDisposition(ContentDisposition.attachment().filename(filename).build());
        return new ResponseEntity<>(csv, headers, HttpStatus.OK);
    }
}
