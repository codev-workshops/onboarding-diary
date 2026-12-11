package com.codev.diary.feedback;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;

/** Immutable feedback entry between a manager and an assigned recruit (G8). */
@Entity
@Table(name = "feedback")
public class Feedback {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "author_id", nullable = false, updatable = false)
    private Long authorId;

    @Column(name = "recipient_id", nullable = false, updatable = false)
    private Long recipientId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 30)
    private FeedbackDirection direction;

    @Column(updatable = false)
    private Short rating;

    @Column(nullable = false, updatable = false, length = 4000)
    private String body;

    @Column(name = "is_anonymous", nullable = false, updatable = false)
    private boolean anonymous;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Feedback() {}

    public Feedback(Long authorId, Long recipientId, FeedbackDirection direction, Short rating, String body) {
        this(authorId, recipientId, direction, rating, body, false);
    }

    public Feedback(
            Long authorId,
            Long recipientId,
            FeedbackDirection direction,
            Short rating,
            String body,
            boolean anonymous) {
        this.authorId = authorId;
        this.recipientId = recipientId;
        this.direction = direction;
        this.rating = rating;
        this.body = body;
        this.anonymous = anonymous;
    }

    @PrePersist
    void onCreate() {
        createdAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public Long getAuthorId() {
        return authorId;
    }

    public Long getRecipientId() {
        return recipientId;
    }

    public FeedbackDirection getDirection() {
        return direction;
    }

    public Short getRating() {
        return rating;
    }

    public String getBody() {
        return body;
    }

    public boolean isAnonymous() {
        return anonymous;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    @Override
    public String toString() {
        return "Feedback{id="
                + id
                + ", recipientId="
                + recipientId
                + ", direction="
                + direction
                + ", anonymous="
                + anonymous
                + ", createdAt="
                + createdAt
                + "}";
    }
}
