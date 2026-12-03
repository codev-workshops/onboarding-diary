package com.onboardingdiary.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Many-to-many link between a Task and an Issue of the same Recruit (US-59). */
@Entity
@Table(name = "task_issue_links")
@Getter
@Setter
@NoArgsConstructor
public class TaskIssueLink {

    @EmbeddedId
    private Key id;

    @MapsId("taskId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "task_id")
    private Task task;

    @MapsId("issueId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "issue_id")
    private Issue issue;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "created_by", nullable = false, updatable = false)
    private User createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public TaskIssueLink(Task task, Issue issue, User createdBy, Instant createdAt) {
        this.id = new Key(task.getId(), issue.getId());
        this.task = task;
        this.issue = issue;
        this.createdBy = createdBy;
        this.createdAt = createdAt;
    }

    @Embeddable
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode
    public static class Key implements Serializable {

        @JdbcTypeCode(SqlTypes.VARCHAR)
        @Column(name = "task_id", length = 36)
        private UUID taskId;

        @JdbcTypeCode(SqlTypes.VARCHAR)
        @Column(name = "issue_id", length = 36)
        private UUID issueId;
    }
}
