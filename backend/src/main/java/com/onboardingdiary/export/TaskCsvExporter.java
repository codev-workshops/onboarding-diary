package com.onboardingdiary.export;

import com.onboardingdiary.domain.TaskPriority;
import com.onboardingdiary.domain.TaskStatus;
import com.onboardingdiary.dto.TaskResponse;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class TaskCsvExporter {

    public byte[] export(List<TaskResponse> tasks, boolean includeAssigneeColumn) {
        StringBuilder sb = new StringBuilder();
        if (includeAssigneeColumn) {
            sb.append(CsvWriterUtil.toRow(List.of(
                    "Date", "Assignee", "Created By", "Title", "Category", "Priority", "Status", "Due Date", "Estimate (h)", "Time Spent (h)",
                    "Tags", "Checklist", "Description"
            )));
        } else {
            sb.append(CsvWriterUtil.toRow(List.of(
                    "Date", "Created By", "Title", "Category", "Priority", "Status", "Due Date", "Estimate (h)", "Time Spent (h)",
                    "Tags", "Checklist", "Description"
            )));
        }

        for (TaskResponse task : tasks) {
            String date = task.entryDate() != null ? task.entryDate().toString() : "";
            String priority = formatPriority(task.priority());
            String status = formatStatus(task.status());
            String tags = task.tags() != null ? String.join("; ", task.tags()) : "";
            String checklist = task.checklist() != null && task.checklist().name() != null ? task.checklist().name() : "";
            if (includeAssigneeColumn) {
                sb.append(CsvWriterUtil.toRow(List.of(
                        date,
                        task.assigneeName() != null ? task.assigneeName() : "",
                        createdBy(task),
                        task.title(),
                        task.categoryName() != null ? task.categoryName() : "",
                        priority,
                        status,
                        task.dueDate() != null ? task.dueDate().toString() : "",
                        hours(task.estimateHours()),
                        hours(BigDecimal.valueOf(task.timeSpentMinutes()).divide(SIXTY, 2, RoundingMode.HALF_UP)),
                        tags,
                        checklist,
                        task.description()
                )));
            } else {
                sb.append(CsvWriterUtil.toRow(List.of(
                        date,
                        createdBy(task),
                        task.title(),
                        task.categoryName() != null ? task.categoryName() : "",
                        priority,
                        status,
                        task.dueDate() != null ? task.dueDate().toString() : "",
                        hours(task.estimateHours()),
                        hours(BigDecimal.valueOf(task.timeSpentMinutes()).divide(SIXTY, 2, RoundingMode.HALF_UP)),
                        tags,
                        checklist,
                        task.description()
                )));
            }
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static final BigDecimal SIXTY = BigDecimal.valueOf(60);

    /** Plain hours, e.g. {@code 1.5}; empty when unset. */
    private static String hours(BigDecimal hours) {
        return hours == null ? "" : hours.stripTrailingZeros().toPlainString();
    }

    /** Shown only when someone other than the assignee created the task. */
    private static String createdBy(TaskResponse task) {
        if (task.creatorId() == null || task.creatorId().equals(task.assigneeId())) {
            return "";
        }
        return task.creatorName() != null ? task.creatorName() : "";
    }

    private String formatStatus(TaskStatus status) {
        if (status == null) {
            return "";
        }
        return switch (status) {
            case DRAFT -> "Draft";
            case TODO -> "To Do";
            case IN_PROGRESS -> "In Progress";
            case BLOCKED -> "Blocked";
            case COMPLETED -> "Completed";
        };
    }

    private String formatPriority(TaskPriority priority) {
        if (priority == null) {
            return "";
        }
        return switch (priority) {
            case LOW -> "Low";
            case MEDIUM -> "Medium";
            case HIGH -> "High";
        };
    }
}
