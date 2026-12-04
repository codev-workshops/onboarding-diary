package com.onboardingdiary.export;

import com.onboardingdiary.dto.ChecklistDtos.ChecklistProgressDto;
import com.onboardingdiary.dto.DashboardAnalyticsDtos.CategoryBreakdownRow;
import com.onboardingdiary.dto.ManagementReportDtos.FeedbackThemeRow;
import com.onboardingdiary.dto.ManagementReportDtos.FeedbackThemesResponse;
import com.onboardingdiary.dto.ManagementReportDtos.OpenRiskRow;
import com.onboardingdiary.dto.ManagementReportDtos.OpenRisksResponse;
import com.onboardingdiary.dto.ManagementReportDtos.RecruitProgressSummaryResponse;
import com.onboardingdiary.dto.ManagementReportDtos.TeamRollupRow;
import com.onboardingdiary.dto.ManagementReportDtos.TeamRollupResponse;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class ManagementReportCsvExporter {

    public byte[] exportRecruitProgress(RecruitProgressSummaryResponse r) {
        StringBuilder sb = new StringBuilder();
        sb.append(CsvWriterUtil.toRow(List.of("Section", "Label", "Value")));

        sb.append(row("Header", "Recruit", str(r.recruitName())));
        sb.append(row("Header", "Email", str(r.recruitEmail())));
        sb.append(row("Header", "Department", str(r.departmentName())));
        sb.append(row("Header", "Manager", str(r.managerName())));
        sb.append(row("Header", "Start Date", dateStr(r.recruitSince())));
        sb.append(row("Header", "Date From", r.dateFrom() != null ? r.dateFrom().toString() : "All time"));
        sb.append(row("Header", "Date To", r.dateTo() != null ? r.dateTo().toString() : "All time"));
        sb.append(row("Header", "Generated At", r.generatedAt() != null ? r.generatedAt().toString() : ""));

        sb.append(row("Summary", "Published Tasks", String.valueOf(r.totalTasks())));
        sb.append(row("Summary", "Completed Tasks", String.valueOf(r.completedTasks())));
        sb.append(row("Summary", "Task Completion %", r.completionPercent() + "%"));
        sb.append(row("Summary", "Blocked Tasks", String.valueOf(r.blockedTasks())));
        sb.append(row("Summary", "Overdue Tasks", String.valueOf(r.overdueTasks())));
        sb.append(row("Summary", "Estimated Hours", decStr(r.estimatedHours())));
        sb.append(row("Summary", "Logged Hours", decStr(r.loggedHours())));

        for (CategoryBreakdownRow c : r.tasksByCategory()) {
            sb.append(row(
                    "Tasks by Category",
                    c.categoryName(),
                    c.total() + " (Completed: " + c.completed() + ", Blocked: " + c.blocked() + ")"
            ));
        }

        for (Map.Entry<String, Long> e : r.tasksByPriority().entrySet()) {
            sb.append(row("Tasks by Priority", e.getKey(), String.valueOf(e.getValue())));
        }

        for (Map.Entry<String, Long> e : r.issuesBySeverity().entrySet()) {
            sb.append(row("Open Issues by Severity", e.getKey(), String.valueOf(e.getValue())));
        }

        for (Map.Entry<String, Long> e : r.issuesByStatus().entrySet()) {
            sb.append(row("Issues by Status", e.getKey(), String.valueOf(e.getValue())));
        }

        for (Map.Entry<String, Long> e : r.issuesByResolutionTime().entrySet()) {
            sb.append(row("Issues by Resolution Time", e.getKey(), String.valueOf(e.getValue())));
        }

        sb.append(row(
                "Issues",
                "Average Days to Resolve",
                r.averageDaysToResolve() != null ? r.averageDaysToResolve() + " (" + r.resolvedIssuesCount() + " resolved)" : "N/A"
        ));

        for (Map.Entry<String, Long> e : r.feedbackByType().entrySet()) {
            sb.append(row("Feedback by Type", e.getKey(), String.valueOf(e.getValue())));
        }

        for (ChecklistProgressDto cl : r.checklists()) {
            sb.append(row(
                    "Checklists",
                    cl.checklistName(),
                    cl.completedTasks() + "/" + cl.totalTasks()
                            + " tasks, est " + decStr(cl.completedEstimateHours()) + "/" + decStr(cl.totalEstimateHours())
                            + "h, logged " + decStr(cl.loggedHours()) + "h, overdue " + cl.overdueTasks()
            ));
        }

        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    public byte[] exportTeamRollup(TeamRollupResponse r) {
        StringBuilder sb = new StringBuilder();
        sb.append(CsvWriterUtil.toRow(List.of(
                "Recruit", "Email", "Department", "Manager", "Start Date",
                "Tasks Published", "Tasks Completed", "Completion %",
                "Blocked", "Overdue", "Estimated (h)", "Logged (h)",
                "Open High/Critical Issues",
                "Feedback Positive", "Feedback Suggestion", "Feedback Concern",
                "Last Activity Date"
        )));
        for (TeamRollupRow row : r.rows()) {
            sb.append(CsvWriterUtil.toRow(List.of(
                    str(row.recruitName()),
                    str(row.recruitEmail()),
                    str(row.departmentName()),
                    str(row.managerName()),
                    dateStr(row.recruitSince()),
                    String.valueOf(row.tasksPublished()),
                    String.valueOf(row.tasksCompleted()),
                    row.completionPercent() + "%",
                    String.valueOf(row.tasksBlocked()),
                    String.valueOf(row.tasksOverdue()),
                    decStr(row.estimatedHours()),
                    decStr(row.loggedHours()),
                    String.valueOf(row.openHighCriticalIssues()),
                    String.valueOf(row.feedbackPositive()),
                    String.valueOf(row.feedbackSuggestion()),
                    String.valueOf(row.feedbackConcern()),
                    dateStr(row.lastActivityDate())
            )));
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    public byte[] exportOpenRisks(OpenRisksResponse r) {
        StringBuilder sb = new StringBuilder();
        sb.append(CsvWriterUtil.toRow(List.of(
                "Recruit", "Manager", "Issue Title", "Severity", "Status",
                "Published Date", "Days Open", "Blocked Task Count", "Blocked Tasks"
        )));
        for (OpenRiskRow row : r.rows()) {
            sb.append(CsvWriterUtil.toRow(List.of(
                    str(row.recruitName()),
                    str(row.managerName()),
                    str(row.title()),
                    str(row.severity()),
                    str(row.status()),
                    dateStr(row.publishedDate()),
                    String.valueOf(row.daysOpen()),
                    String.valueOf(row.blockedTaskCount()),
                    String.join("; ", row.blockedTaskTitles())
            )));
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    public byte[] exportFeedbackThemes(FeedbackThemesResponse r) {
        StringBuilder sb = new StringBuilder();
        sb.append(CsvWriterUtil.toRow(List.of(
                "Cohort", "Department", "Recruits",
                "Positive", "Positive %",
                "Suggestion", "Suggestion %",
                "Concern", "Concern %",
                "Open", "Closed", "Total Feedback"
        )));
        for (FeedbackThemeRow row : r.rows()) {
            sb.append(CsvWriterUtil.toRow(List.of(
                    str(row.cohort()),
                    str(row.departmentName()),
                    String.valueOf(row.recruitCount()),
                    String.valueOf(row.positiveCount()),
                    row.positivePercent() + "%",
                    String.valueOf(row.suggestionCount()),
                    row.suggestionPercent() + "%",
                    String.valueOf(row.concernCount()),
                    row.concernPercent() + "%",
                    String.valueOf(row.openCount()),
                    String.valueOf(row.closedCount()),
                    String.valueOf(row.totalFeedback())
            )));
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static String row(String section, String label, String value) {
        return CsvWriterUtil.toRow(List.of(section, label, value));
    }

    private static String str(String s) {
        return s != null ? s : "";
    }

    private static String dateStr(LocalDate d) {
        return d != null ? d.toString() : "";
    }

    private static String decStr(BigDecimal d) {
        return d != null ? d.stripTrailingZeros().toPlainString() : "0";
    }
}
