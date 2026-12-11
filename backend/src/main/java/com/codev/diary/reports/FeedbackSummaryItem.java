package com.codev.diary.reports;

public record FeedbackSummaryItem(
        long recruitId,
        String fullName,
        String email,
        long feedbackCount,
        long ratedFeedbackCount,
        Double averageRating) {}
