package com.onboardingdiary.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "feedback")
@Getter
@Setter
@NoArgsConstructor
public class Feedback extends OwnedDiaryEntry {

    @Column(name = "subject", length = 200, nullable = false)
    private String subject;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", length = 32, nullable = false)
    private FeedbackType type;

    @Column(name = "details", length = 4000, nullable = false)
    private String details;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 32, nullable = false)
    private FeedbackStatus status = FeedbackStatus.DRAFT;
}
