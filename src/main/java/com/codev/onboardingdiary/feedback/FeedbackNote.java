package com.codev.onboardingdiary.feedback;

import com.codev.onboardingdiary.entry.DiaryEntry;
import com.codev.onboardingdiary.user.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDate;

@Entity
@Table(name = "feedback_notes")
public class FeedbackNote extends DiaryEntry {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "author_id", nullable = false, updatable = false)
    private User author;

    @Column(name = "feedback_date", nullable = false)
    private LocalDate feedbackDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private FeedbackSource source;

    @Column(name = "given_by", length = 100)
    private String givenBy;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15)
    private FeedbackSentiment sentiment = FeedbackSentiment.NEUTRAL;

    @Column(nullable = false, length = 4000)
    private String content;

    @Override
    public LocalDate getEntryDate() {
        return feedbackDate;
    }

    public User getAuthor() { return author; }
    public void setAuthor(User author) { this.author = author; }
    public LocalDate getFeedbackDate() { return feedbackDate; }
    public void setFeedbackDate(LocalDate feedbackDate) { this.feedbackDate = feedbackDate; }
    public FeedbackSource getSource() { return source; }
    public void setSource(FeedbackSource source) { this.source = source; }
    public String getGivenBy() { return givenBy; }
    public void setGivenBy(String givenBy) { this.givenBy = givenBy; }
    public FeedbackSentiment getSentiment() { return sentiment; }
    public void setSentiment(FeedbackSentiment sentiment) { this.sentiment = sentiment; }
    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
}
