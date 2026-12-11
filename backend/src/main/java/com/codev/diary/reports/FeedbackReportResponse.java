package com.codev.diary.reports;

import com.codev.diary.feedback.AnonymousFeedbackSummaryDto;
import java.time.LocalDate;
import java.util.List;

public record FeedbackReportResponse(
        LocalDate from,
        LocalDate to,
        Long recruitId,
        List<FeedbackSummaryItem> items,
        AnonymousFeedbackSummaryDto anonymousSummary) {}
