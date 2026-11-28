package com.codev.onboardingdiary.report;

import com.codev.onboardingdiary.report.ReportService.GeneratedReport;
import com.codev.onboardingdiary.security.CurrentUser;
import java.time.LocalDate;
import java.util.List;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/reports")
public class ReportController {

    private final ReportService service;

    public ReportController(ReportService service) {
        this.service = service;
    }

    @GetMapping("/recruits/{recruitId}")
    public ResponseEntity<byte[]> recruit(@PathVariable Long recruitId, @RequestParam LocalDate from,
                                          @RequestParam LocalDate to, @RequestParam String format,
                                          @RequestParam(required = false) String sections) {
        return download(service.recruitReport(CurrentUser.get(), recruitId, from, to, format, sections));
    }

    @GetMapping("/team")
    @PreAuthorize("hasAnyRole('MANAGER', 'ADMIN')")
    public ResponseEntity<byte[]> team(@RequestParam LocalDate from, @RequestParam LocalDate to,
                                       @RequestParam String format,
                                       @RequestParam(required = false) String sections,
                                       @RequestParam(required = false) Long managerId,
                                       @RequestParam(required = false) List<Long> recruitIds) {
        return download(service.teamReport(CurrentUser.get(), managerId, recruitIds, from, to, format, sections));
    }

    private ResponseEntity<byte[]> download(GeneratedReport report) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(report.format().contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(report.filename()).build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(report.content());
    }
}
