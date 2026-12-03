package com.onboardingdiary.export;

import com.onboardingdiary.dto.AdditionalNoteResponse;
import com.onboardingdiary.dto.FeedbackResponse;
import com.onboardingdiary.dto.IssueResponse;
import com.onboardingdiary.dto.TaskResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

@Component
public class CombinedReportCsvExporter {

    static final List<String> HEADERS = List.of(
            "Entry Type",
            "Date",
            "Recruit",
            "Title / Subject",
            "Category / Type / Severity",
            "Priority",
            "Status",
            "Details / Content",
            "Tags / Resolution Notes"
    );

    private record Row(LocalDate date, Instant createdAt, List<String> cells) {
    }

    public byte[] export(
            List<TaskResponse> tasks,
            List<IssueResponse> issues,
            List<FeedbackResponse> feedback,
            List<AdditionalNoteResponse> notes
    ) {
        List<Row> rows = new ArrayList<>();
        for (TaskResponse t : tasks) {
            rows.add(row(t.entryDate(), t.createdAt(), "Task", t.assigneeName(), t.title(),
                    t.categoryName(), label(t.priority()), label(t.status()), t.description(), ""));
        }
        for (IssueResponse i : issues) {
            rows.add(row(i.entryDate(), i.createdAt(), "Issue", i.ownerName(), i.title(),
                    label(i.severity()), "", label(i.status()), i.description(), i.resolutionNotes()));
        }
        for (FeedbackResponse f : feedback) {
            rows.add(row(f.entryDate(), f.createdAt(), "Feedback", f.ownerName(), f.subject(),
                    label(f.type()), "", label(f.status()), f.details(), ""));
        }
        for (AdditionalNoteResponse n : notes) {
            rows.add(row(n.entryDate(), n.createdAt(), "Note", n.ownerName(), n.title(),
                    "", "", label(n.status()), n.content(), String.join(", ", n.tags())));
        }
        rows.sort(Comparator.comparing(Row::date, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(Row::createdAt, Comparator.nullsLast(Comparator.reverseOrder())));

        StringBuilder sb = new StringBuilder(CsvWriterUtil.toRow(HEADERS));
        rows.forEach(r -> sb.append(CsvWriterUtil.toRow(r.cells())));
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static Row row(
            LocalDate date,
            Instant createdAt,
            String entryType,
            String recruit,
            String title,
            String classification,
            String priority,
            String status,
            String details,
            String extra
    ) {
        List<String> cells = Arrays.asList(
                entryType,
                date != null ? date.toString() : "",
                recruit,
                title,
                classification,
                priority,
                status,
                details,
                extra
        );
        return new Row(date, createdAt, cells);
    }

    static String label(Enum<?> value) {
        if (value == null) {
            return "";
        }
        return switch (value.name()) {
            case "TODO" -> "To Do";
            case "SHARED_WITH_MANAGER" -> "Shared";
            default -> Arrays.stream(value.name().split("_"))
                    .map(w -> w.charAt(0) + w.substring(1).toLowerCase(Locale.ROOT))
                    .collect(Collectors.joining(" "));
        };
    }
}
