package com.onboardingdiary.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/** Create (no {@code version}) or update a time entry; {@code minutes} is 1 to 1440 (one day). */
public record TimeEntryRequest(
        @NotNull(message = "Date is required.")
        LocalDate entryDate,
        @NotNull(message = "Minutes are required.")
        @Min(value = 1, message = "Minutes must be at least 1.")
        @Max(value = 1440, message = "Minutes must be at most 1440.")
        Integer minutes,
        @Size(max = 500, message = "Note must be at most 500 characters.")
        String note,
        Long version
) {
}
