package com.codev.onboardingdiary.analytics;

import java.time.LocalDate;
import java.util.List;

public final class AnalyticsDtos {

    private AnalyticsDtos() {
    }

    public enum Granularity { DAY, WEEK }

    /** One x-axis bucket; {@code start}/{@code end} are clamped to the requested range for click-through links. */
    public record Period(String x, LocalDate start, LocalDate end) {
    }

    public record Point(String x, double y) {
    }

    public record Series(String key, String name, List<Point> points) {
    }

    public record Analytics(LocalDate from, LocalDate to, Granularity granularity, int recruitCount,
                            List<Period> periods, List<Series> series, List<Point> timeByTag) {
    }
}
