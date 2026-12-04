package com.onboardingdiary.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "issues")
@Getter
@Setter
@NoArgsConstructor
public class Issue extends OwnedDiaryEntry {

    @Column(name = "title", length = 200, nullable = false)
    private String title;

    @Column(name = "description", length = 4000, nullable = false)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "severity", length = 32, nullable = false)
    private IssueSeverity severity = IssueSeverity.MEDIUM;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 32, nullable = false)
    private IssueStatus status = IssueStatus.DRAFT;

    @Column(name = "resolution_notes", length = 4000)
    private String resolutionNotes;

    @Column(name = "published_at")
    private Instant publishedAt;

    @Column(name = "resolved_at")
    private Instant resolvedAt;
}
