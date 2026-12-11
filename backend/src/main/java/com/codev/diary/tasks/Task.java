package com.codev.diary.tasks;

import com.codev.diary.common.AuditableEntity;
import com.codev.diary.common.InvalidTransitionException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import org.hibernate.annotations.DynamicUpdate;

@Entity
@DynamicUpdate
@Table(name = "tasks")
public class Task extends AuditableEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "recruit_id", nullable = false)
    private Long recruitId;

    @Column(name = "created_by", nullable = false)
    private Long createdBy;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(length = 4000)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private TaskCategory category;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TaskStatus status = TaskStatus.TODO;

    @Column(name = "due_date")
    private LocalDate dueDate;

    @Column(name = "completed_at")
    private Instant completedAt;

    protected Task() {}

    public Task(
            Long recruitId,
            Long createdBy,
            String title,
            String description,
            TaskCategory category,
            LocalDate dueDate) {
        this.recruitId = recruitId;
        this.createdBy = createdBy;
        this.title = title;
        this.description = description;
        this.category = category;
        this.dueDate = dueDate;
    }

    public boolean isOverdue(LocalDate today) {
        return dueDate != null && dueDate.isBefore(today) && status != TaskStatus.DONE;
    }

    public void transitionTo(TaskStatus next, Instant now) {
        if (!status.canTransitionTo(next)) {
            throw InvalidTransitionException.of(status, next);
        }
        if (next == TaskStatus.DONE) {
            this.completedAt = now;
        } else if (this.status == TaskStatus.DONE) {
            this.completedAt = null;
        }
        this.status = next;
    }

    public Long getId() {
        return id;
    }

    public Long getRecruitId() {
        return recruitId;
    }

    public Long getCreatedBy() {
        return createdBy;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public TaskCategory getCategory() {
        return category;
    }

    public void setCategory(TaskCategory category) {
        this.category = category;
    }

    public TaskStatus getStatus() {
        return status;
    }

    public LocalDate getDueDate() {
        return dueDate;
    }

    public void setDueDate(LocalDate dueDate) {
        this.dueDate = dueDate;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }
}
