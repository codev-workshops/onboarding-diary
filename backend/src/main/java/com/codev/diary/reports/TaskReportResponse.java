package com.codev.diary.reports;

import java.time.LocalDate;
import java.util.List;

public record TaskReportResponse(
        LocalDate from, LocalDate to, Long recruitId, long totalTasks, List<TaskCategoryStatusItem> items) {}
