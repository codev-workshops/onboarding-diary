package com.codev.diary.feedback;

import java.util.List;

/** K-anonymous aggregated summary of anonymous recruit-to-manager feedback. */
public record AnonymousFeedbackSummaryDto(
        boolean eligible,
        int minCohortSize,
        long cohortSize,
        Long feedbackCount,
        Long ratedFeedbackCount,
        Double averageRating,
        List<String> comments) {

    public static final int DEFAULT_MIN_COHORT_SIZE = 3;

    public static AnonymousFeedbackSummaryDto suppressed(long cohortSize) {
        return new AnonymousFeedbackSummaryDto(
                false, DEFAULT_MIN_COHORT_SIZE, cohortSize, null, null, null, List.of());
    }
}
