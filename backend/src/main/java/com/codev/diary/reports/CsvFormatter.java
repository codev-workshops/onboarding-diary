package com.codev.diary.reports;

import com.codev.diary.dashboard.RecruitProgressItem;
import java.time.LocalDate;

/** RFC 4180 CSV serializer with formula-injection neutralization for string cells. */
public final class CsvFormatter {

    private static final String CRLF = "\r\n";

    private CsvFormatter() {}

    public static String escapeText(String value) {
        if (value == null) {
            return "";
        }
        String safe = neutralizeFormula(value);
        if (needsQuoting(safe)) {
            return "\"" + safe.replace("\"", "\"\"") + "\"";
        }
        return safe;
    }

    public static String formatValue(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof Number || value instanceof Boolean || value instanceof LocalDate) {
            return value.toString();
        }
        return escapeText(value.toString());
    }

    public static String formatRecruitProgress(RecruitProgressReportResponse report) {
        StringBuilder sb = new StringBuilder();
        sb.append("recruitId,fullName,email,managerName,startDate,active,tasksDone,tasksTotal,completionPercent,overdueTasks,openIssues")
                .append(CRLF);
        for (RecruitProgressItem item : report.items()) {
            sb.append(item.recruitId()).append(',')
                    .append(escapeText(item.fullName())).append(',')
                    .append(escapeText(item.email())).append(',')
                    .append(escapeText(item.managerName())).append(',')
                    .append(formatValue(item.startDate())).append(',')
                    .append(item.active()).append(',')
                    .append(item.tasksDone()).append(',')
                    .append(item.tasksTotal()).append(',')
                    .append(item.completionPercent()).append(',')
                    .append(item.overdueTasks()).append(',')
                    .append(item.openIssues())
                    .append(CRLF);
        }
        return sb.toString();
    }

    public static String formatTasks(TaskReportResponse report) {
        StringBuilder sb = new StringBuilder();
        sb.append("category,status,count").append(CRLF);
        for (TaskCategoryStatusItem item : report.items()) {
            sb.append(escapeText(item.category())).append(',')
                    .append(escapeText(item.status())).append(',')
                    .append(item.count())
                    .append(CRLF);
        }
        return sb.toString();
    }

    public static String formatIssues(IssueAgingReportResponse report) {
        StringBuilder sb = new StringBuilder();
        sb.append("ageBucket,priority,count").append(CRLF);
        for (IssueAgingBucketItem item : report.items()) {
            sb.append(escapeText(item.ageBucket())).append(',')
                    .append(escapeText(item.priority())).append(',')
                    .append(item.count())
                    .append(CRLF);
        }
        return sb.toString();
    }

    /** Formats per-recruit non-anonymous feedback rows only (anonymous feedback is never exported per recruit). */
    public static String formatFeedback(FeedbackReportResponse report) {
        StringBuilder sb = new StringBuilder();
        sb.append("recruitId,fullName,email,feedbackCount,ratedFeedbackCount,averageRating")
                .append(CRLF);
        for (FeedbackSummaryItem item : report.items()) {
            sb.append(item.recruitId()).append(',')
                    .append(escapeText(item.fullName())).append(',')
                    .append(escapeText(item.email())).append(',')
                    .append(item.feedbackCount()).append(',')
                    .append(item.ratedFeedbackCount()).append(',')
                    .append(formatValue(item.averageRating()))
                    .append(CRLF);
        }
        return sb.toString();
    }

    private static String neutralizeFormula(String value) {
        if (value.isEmpty()) {
            return value;
        }
        char first = value.charAt(0);
        if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
            return "'" + value;
        }
        return value;
    }

    private static boolean needsQuoting(String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == ',' || c == '"' || c == '\r' || c == '\n') {
                return true;
            }
        }
        return false;
    }
}
