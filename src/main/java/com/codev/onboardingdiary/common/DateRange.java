package com.codev.onboardingdiary.common;

import java.time.LocalDate;

public record DateRange(LocalDate from, LocalDate to) {

    public static DateRange ofOptional(LocalDate from, LocalDate to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw ApiException.invalidField("from", "must be on or before 'to'");
        }
        return new DateRange(from, to);
    }

    public static void checkQuery(String q) {
        if (q != null && q.length() > 100) {
            throw ApiException.invalidField("q", "must be at most 100 characters");
        }
    }
}
