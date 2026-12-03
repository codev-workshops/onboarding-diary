package com.onboardingdiary.export;

import com.onboardingdiary.domain.TaskPriority;
import com.onboardingdiary.domain.TaskStatus;
import com.onboardingdiary.dto.TaskResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class TaskCsvExporter {

    public byte[] export(List<TaskResponse> tasks, boolean includeAssigneeColumn) {
        StringBuilder sb = new StringBuilder();
        if (includeAssigneeColumn) {
            sb.append(CsvWriterUtil.toRow(List.of(
                    "Date", "Assignee", "Created By", "Title", "Category", "Priority", "Status", "Description"
            )));
        } else {
            sb.append(CsvWriterUtil.toRow(List.of(
                    "Date", "Created By", "Title", "Category", "Priority", "Status", "Description"
            )));
        }

        for (TaskResponse task : tasks) {
            String date = task.entryDate() != null ? task.entryDate().toString() : "";
            String priority = formatPriority(task.priority());
            String status = formatStatus(task.status());
            if (includeAssigneeColumn) {
                sb.append(CsvWriterUtil.toRow(List.of(
                        date,
                        task.assigneeName() != null ? task.assigneeName() : "",
                        createdBy(task),
                        task.title(),
                        task.categoryName() != null ? task.categoryName() : "",
                        priority,
                        status,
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
                        task.description()
                )));
            }
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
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
