package com.codev.diary.reports;

import java.time.LocalDate;
import java.util.List;

public record IssueAgingReportResponse(
        LocalDate from, LocalDate to, Long recruitId, long totalOpenIssues, List<IssueAgingBucketItem> items) {}
