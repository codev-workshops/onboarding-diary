package com.codev.diary.reports;

import com.codev.diary.security.AuthenticatedUser;
import com.codev.diary.security.CurrentUser;
import com.codev.diary.security.RoleExpressions;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/reports")
public class ReportController {

    public static final String TEXT_CSV_VALUE = "text/csv";
    private static final MediaType TEXT_CSV = new MediaType("text", "csv", StandardCharsets.UTF_8);

    private final ReportService reportService;

    public ReportController(ReportService reportService) {
        this.reportService = reportService;
    }

    @GetMapping(
            value = "/recruit-progress",
            produces = {MediaType.APPLICATION_JSON_VALUE, TEXT_CSV_VALUE})
    @PreAuthorize(RoleExpressions.MANAGER_OR_ADMIN)
    public ResponseEntity<Object> recruitProgress(
            @CurrentUser AuthenticatedUser caller,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long recruitId,
            @RequestHeader(value = HttpHeaders.ACCEPT, required = false) String accept) {
        RecruitProgressReportResponse report = reportService.getRecruitProgress(caller, from, to, recruitId);
        if (wantsCsv(accept)) {
            return csvResponse("recruit-progress.csv", CsvFormatter.formatRecruitProgress(report));
        }
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(report);
    }

    @GetMapping(
            value = "/tasks",
            produces = {MediaType.APPLICATION_JSON_VALUE, TEXT_CSV_VALUE})
    @PreAuthorize(RoleExpressions.MANAGER_OR_ADMIN)
    public ResponseEntity<Object> tasks(
            @CurrentUser AuthenticatedUser caller,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long recruitId,
            @RequestHeader(value = HttpHeaders.ACCEPT, required = false) String accept) {
        TaskReportResponse report = reportService.getTaskReport(caller, from, to, recruitId);
        if (wantsCsv(accept)) {
            return csvResponse("tasks-report.csv", CsvFormatter.formatTasks(report));
        }
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(report);
    }

    @GetMapping(
            value = "/issues",
            produces = {MediaType.APPLICATION_JSON_VALUE, TEXT_CSV_VALUE})
    @PreAuthorize(RoleExpressions.MANAGER_OR_ADMIN)
    public ResponseEntity<Object> issues(
            @CurrentUser AuthenticatedUser caller,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long recruitId,
            @RequestHeader(value = HttpHeaders.ACCEPT, required = false) String accept) {
        IssueAgingReportResponse report = reportService.getIssueAgingReport(caller, from, to, recruitId);
        if (wantsCsv(accept)) {
            return csvResponse("issues-report.csv", CsvFormatter.formatIssues(report));
        }
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(report);
    }

    @GetMapping(
            value = "/feedback",
            produces = {MediaType.APPLICATION_JSON_VALUE, TEXT_CSV_VALUE})
    @PreAuthorize(RoleExpressions.MANAGER_OR_ADMIN)
    public ResponseEntity<Object> feedback(
            @CurrentUser AuthenticatedUser caller,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long recruitId,
            @RequestHeader(value = HttpHeaders.ACCEPT, required = false) String accept) {
        FeedbackReportResponse report = reportService.getFeedbackReport(caller, from, to, recruitId);
        if (wantsCsv(accept)) {
            return csvResponse("feedback-report.csv", CsvFormatter.formatFeedback(report));
        }
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(report);
    }

    private static ResponseEntity<Object> csvResponse(String filename, String csv) {
        return ResponseEntity.ok()
                .contentType(TEXT_CSV)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .body(csv);
    }

    static boolean wantsCsv(String acceptHeader) {
        if (acceptHeader == null || acceptHeader.isBlank()) {
            return false;
        }
        List<MediaType> mediaTypes = MediaType.parseMediaTypes(acceptHeader);
        double csvQuality = -1.0;
        double jsonQuality = -1.0;
        for (MediaType mt : mediaTypes) {
            if ("text".equalsIgnoreCase(mt.getType()) && "csv".equalsIgnoreCase(mt.getSubtype())) {
                csvQuality = Math.max(csvQuality, mt.getQualityValue());
            } else if ("application".equalsIgnoreCase(mt.getType()) && "json".equalsIgnoreCase(mt.getSubtype())) {
                jsonQuality = Math.max(jsonQuality, mt.getQualityValue());
            }
        }
        return csvQuality > 0.0 && csvQuality >= jsonQuality;
    }
}
