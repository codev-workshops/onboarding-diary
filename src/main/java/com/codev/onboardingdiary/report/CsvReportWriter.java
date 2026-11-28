package com.codev.onboardingdiary.report;

import static com.codev.onboardingdiary.common.CsvSafe.cell;

import com.codev.onboardingdiary.feedback.FeedbackNote;
import com.codev.onboardingdiary.issue.Issue;
import com.codev.onboardingdiary.note.GeneralNote;
import com.codev.onboardingdiary.report.ReportData.RecruitSection;
import com.codev.onboardingdiary.task.Task;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import org.springframework.stereotype.Component;

/** One CSV file, one row per entry, sorted by recruit, date and type. Cells are formula-injection safe. */
@Component
public class CsvReportWriter {

    static final String[] HEADER = {"recruit_username", "recruit_name", "record_type", "entry_date", "title",
            "status", "priority_or_severity", "category_or_source", "sentiment", "time_spent_minutes", "tags",
            "details", "author", "created_at"};

    private record Row(LocalDate date, int typeOrder, Instant createdAt, List<String> values) {
    }

    public byte[] write(ReportData data) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (OutputStreamWriter writer = new OutputStreamWriter(out, StandardCharsets.UTF_8)) {
            writer.write('\uFEFF');
            CSVPrinter printer = new CSVPrinter(writer, CSVFormat.DEFAULT.builder().setHeader(HEADER).get());
            for (RecruitSection r : data.recruits()) {
                List<Row> rows = new ArrayList<>();
                if (data.sections().contains(ReportSection.TASKS)) {
                    r.tasks().forEach(t -> rows.add(task(r, t)));
                }
                if (data.sections().contains(ReportSection.ISSUES)) {
                    r.issues().forEach(i -> rows.add(issue(r, i)));
                }
                if (data.sections().contains(ReportSection.FEEDBACK)) {
                    r.feedback().forEach(f -> rows.add(feedback(r, f)));
                }
                if (data.sections().contains(ReportSection.NOTES)) {
                    r.notes().forEach(n -> rows.add(note(r, n)));
                }
                rows.sort(Comparator.comparing(Row::date).thenComparingInt(Row::typeOrder)
                        .thenComparing(Row::createdAt));
                for (Row row : rows) {
                    printer.printRecord(row.values().stream().map(v -> cell(v)).toList());
                }
            }
            printer.flush();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        return out.toByteArray();
    }

    private Row task(RecruitSection r, Task t) {
        return new Row(t.getTaskDate(), 0, t.getCreatedAt(), List.of(r.username(), r.fullName(), "TASK",
                str(t.getTaskDate()), t.getTitle(), t.getStatus().name(), t.getPriority().name(), "", "",
                str(t.getTimeSpentMinutes()), tags(t.getTags()), str(t.getDescription()), r.fullName(),
                str(t.getCreatedAt())));
    }

    private Row issue(RecruitSection r, Issue i) {
        String details = str(i.getDescription());
        if (i.getResolution() != null) {
            details = details.isEmpty() ? "Resolution: " + i.getResolution()
                    : details + " | Resolution: " + i.getResolution();
        }
        return new Row(i.getIssueDate(), 1, i.getCreatedAt(), List.of(r.username(), r.fullName(), "ISSUE",
                str(i.getIssueDate()), i.getTitle(), i.getStatus().name(), i.getSeverity().name(),
                i.getCategory().name(), "", "", tags(i.getTags()), details, r.fullName(), str(i.getCreatedAt())));
    }

    private Row feedback(RecruitSection r, FeedbackNote f) {
        String details = f.getGivenBy() == null ? f.getContent() : "Given by: " + f.getGivenBy() + " | " + f.getContent();
        return new Row(f.getFeedbackDate(), 2, f.getCreatedAt(), List.of(r.username(), r.fullName(), "FEEDBACK",
                str(f.getFeedbackDate()), "", "", "", f.getSource().name(), f.getSentiment().name(), "",
                tags(f.getTags()), details, f.getAuthor().getFullName(), str(f.getCreatedAt())));
    }

    private Row note(RecruitSection r, GeneralNote n) {
        return new Row(n.getNoteDate(), 3, n.getCreatedAt(), List.of(r.username(), r.fullName(), "NOTE",
                str(n.getNoteDate()), n.getTitle(), n.isPinned() ? "PINNED" : "", "", "", "", "", tags(n.getTags()),
                n.getContent(), r.fullName(), str(n.getCreatedAt())));
    }

    private static String tags(String stored) {
        return stored == null ? "" : stored.replace(',', ';');
    }

    private static String str(Object value) {
        return value == null ? "" : value.toString();
    }
}
