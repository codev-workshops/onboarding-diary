package com.codev.diary.tasks;

import java.time.Instant;
import java.time.LocalDate;

public record TaskDto(
        Long id,
        Long recruitId,
        String recruitName,
        Long createdBy,
        String title,
        String description,
        TaskCategory category,
        TaskStatus status,
        LocalDate dueDate,
        boolean overdue,
        Instant completedAt,
        Instant createdAt,
        Instant updatedAt) {

    public static TaskDto from(Task task, String recruitName, LocalDate today) {
        return new TaskDto(
                task.getId(),
                task.getRecruitId(),
                recruitName,
                task.getCreatedBy(),
                task.getTitle(),
                task.getDescription(),
                task.getCategory(),
                task.getStatus(),
                task.getDueDate(),
                task.isOverdue(today),
                task.getCompletedAt(),
                task.getCreatedAt(),
                task.getUpdatedAt());
    }
}
