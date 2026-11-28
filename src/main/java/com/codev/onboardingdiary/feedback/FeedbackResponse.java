package com.codev.onboardingdiary.feedback;

import com.codev.onboardingdiary.common.TagUtils;
import com.codev.onboardingdiary.user.Role;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record FeedbackResponse(Long id, Long recruitId, Author author, LocalDate feedbackDate, FeedbackSource source,
                               String givenBy, FeedbackSentiment sentiment, String content, List<String> tags,
                               boolean editable, Instant createdAt, Instant updatedAt, int version) {

    public record Author(Long id, String fullName, Role role) {
    }

    public static FeedbackResponse of(FeedbackNote f, boolean editable) {
        return new FeedbackResponse(f.getId(), f.getRecruit().getId(),
                new Author(f.getAuthor().getId(), f.getAuthor().getFullName(), f.getAuthor().getRole()),
                f.getFeedbackDate(), f.getSource(), f.getGivenBy(), f.getSentiment(), f.getContent(),
                TagUtils.toList(f.getTags()), editable, f.getCreatedAt(), f.getUpdatedAt(), f.getVersion());
    }
}
