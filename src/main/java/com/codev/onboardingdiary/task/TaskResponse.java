package com.codev.onboardingdiary.task;

import com.codev.onboardingdiary.common.TagUtils;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record TaskResponse(Long id, Long recruitId, String title, String description, LocalDate taskDate,
                           TaskStatus status, TaskPriority priority, Integer timeSpentMinutes, Instant completedAt,
                           List<String> tags, Instant createdAt, Instant updatedAt, int version) {

    public static TaskResponse of(Task t) {
        return new TaskResponse(t.getId(), t.getRecruit().getId(), t.getTitle(), t.getDescription(), t.getTaskDate(),
                t.getStatus(), t.getPriority(), t.getTimeSpentMinutes(), t.getCompletedAt(),
                TagUtils.toList(t.getTags()), t.getCreatedAt(), t.getUpdatedAt(), t.getVersion());
    }
}
