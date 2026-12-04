package com.onboardingdiary.export;

import com.onboardingdiary.domain.IssueSeverity;
import com.onboardingdiary.domain.IssueStatus;
import com.onboardingdiary.dto.IssueResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class IssueCsvExporter {

    public byte[] export(List<IssueResponse> issues, boolean includeRecruitColumn) {
        StringBuilder sb = new StringBuilder();
        if (includeRecruitColumn) {
            sb.append(CsvWriterUtil.toRow(List.of(
                    "Date", "Recruit", "Title", "Severity", "Status", "Tags", "Description", "Resolution Notes"
            )));
        } else {
            sb.append(CsvWriterUtil.toRow(List.of(
                    "Date", "Title", "Severity", "Status", "Tags", "Description", "Resolution Notes"
            )));
        }

        for (IssueResponse issue : issues) {
            String date = issue.entryDate() != null ? issue.entryDate().toString() : "";
            String severity = formatSeverity(issue.severity());
            String status = formatStatus(issue.status());
            String tags = issue.tags() != null ? String.join("; ", issue.tags()) : "";
            String resolution = issue.resolutionNotes() != null ? issue.resolutionNotes() : "";
            if (includeRecruitColumn) {
                sb.append(CsvWriterUtil.toRow(List.of(
                        date,
                        issue.ownerName() != null ? issue.ownerName() : "",
                        issue.title(),
                        severity,
                        status,
                        tags,
                        issue.description(),
                        resolution
                )));
            } else {
                sb.append(CsvWriterUtil.toRow(List.of(
                        date,
                        issue.title(),
                        severity,
                        status,
                        tags,
                        issue.description(),
                        resolution
                )));
            }
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    private String formatStatus(IssueStatus status) {
        if (status == null) {
            return "";
        }
        return switch (status) {
            case DRAFT -> "Draft";
            case OPEN -> "Open";
            case IN_PROGRESS -> "In Progress";
            case RESOLVED -> "Resolved";
        };
    }

    private String formatSeverity(IssueSeverity severity) {
        if (severity == null) {
            return "";
        }
        return switch (severity) {
            case LOW -> "Low";
            case MEDIUM -> "Medium";
            case HIGH -> "High";
            case CRITICAL -> "Critical";
        };
    }
}
