package com.codev.onboardingdiary.task;

import com.codev.onboardingdiary.entry.DiaryEntry;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "tasks")
public class Task extends DiaryEntry {

    @Column(nullable = false, length = 150)
    private String title;

    @Column(length = 4000)
    private String description;

    @Column(name = "task_date", nullable = false)
    private LocalDate taskDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TaskStatus status = TaskStatus.PLANNED;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private TaskPriority priority = TaskPriority.MEDIUM;

    @Column(name = "time_spent_minutes")
    private Integer timeSpentMinutes;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Override
    public LocalDate getEntryDate() {
        return taskDate;
    }

    /** Keeps {@code completedAt} in sync with the status. */
    public void changeStatus(TaskStatus newStatus) {
        if (newStatus == TaskStatus.COMPLETED && status != TaskStatus.COMPLETED) {
            completedAt = Instant.now();
        } else if (newStatus != TaskStatus.COMPLETED) {
            completedAt = null;
        }
        status = newStatus;
    }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public LocalDate getTaskDate() { return taskDate; }
    public void setTaskDate(LocalDate taskDate) { this.taskDate = taskDate; }
    public TaskStatus getStatus() { return status; }
    public TaskPriority getPriority() { return priority; }
    public void setPriority(TaskPriority priority) { this.priority = priority; }
    public Integer getTimeSpentMinutes() { return timeSpentMinutes; }
    public void setTimeSpentMinutes(Integer timeSpentMinutes) { this.timeSpentMinutes = timeSpentMinutes; }
    public Instant getCompletedAt() { return completedAt; }
}
