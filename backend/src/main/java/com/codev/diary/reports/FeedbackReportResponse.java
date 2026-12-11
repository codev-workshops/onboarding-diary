package com.codev.diary.reports;

import java.time.LocalDate;
import java.util.List;

public record FeedbackReportResponse(
        LocalDate from, LocalDate to, Long recruitId, List<FeedbackSummaryItem> items) {}
