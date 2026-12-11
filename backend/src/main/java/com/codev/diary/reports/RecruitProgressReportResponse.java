package com.codev.diary.reports;

import com.codev.diary.dashboard.RecruitProgressItem;
import java.time.LocalDate;
import java.util.List;

public record RecruitProgressReportResponse(
        LocalDate from, LocalDate to, Long recruitId, List<RecruitProgressItem> items) {}
