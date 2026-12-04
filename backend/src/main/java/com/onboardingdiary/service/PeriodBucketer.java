package com.onboardingdiary.service;

import com.onboardingdiary.dto.DashboardAnalyticsDtos.PeriodGranularity;
import com.onboardingdiary.exception.BadRequestException;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Component;

/**
 * Pure, deterministic period bucketing in the configured business time zone (Section 12.3.2, ADR-26).
 */
@Component
public class PeriodBucketer {

    private static final DateTimeFormatter DAY_FORMAT = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH);
    private static final DateTimeFormatter MONTH_FORMAT = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH);

    public record PeriodBucket(
            LocalDate periodStart,
            LocalDate periodEnd,
            String label,
            boolean partial
    ) {
    }

    public List<PeriodBucket> buildBuckets(
            LocalDate from,
            LocalDate to,
            LocalDate today,
            PeriodGranularity granularity
    ) {
        if (from == null || to == null) {
            throw new BadRequestException("VALIDATION_ERROR", "Both date_from and date_to are required.");
        }
        if (from.isAfter(to)) {
            throw new BadRequestException("VALIDATION_ERROR", "From date must be on or before To date.");
        }

        return switch (granularity) {
            case DAY -> buildDayBuckets(from, to, today);
            case WEEK -> buildWeekBuckets(from, to, today);
            case MONTH -> buildMonthBuckets(from, to, today);
        };
    }

    public LocalDate bucketKey(Instant timestamp, ZoneId zone, PeriodGranularity granularity) {
        LocalDate date = timestamp.atZone(zone).toLocalDate();
        return bucketKey(date, granularity);
    }

    public LocalDate bucketKey(LocalDate date, PeriodGranularity granularity) {
        return switch (granularity) {
            case DAY -> date;
            case WEEK -> date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            case MONTH -> date.withDayOfMonth(1);
        };
    }

    public Instant rangeStartInstant(LocalDate from, ZoneId zone) {
        return from.atStartOfDay(zone).toInstant();
    }

    public Instant rangeEndExclusiveInstant(LocalDate to, ZoneId zone) {
        return to.plusDays(1).atStartOfDay(zone).toInstant();
    }

    private List<PeriodBucket> buildDayBuckets(LocalDate from, LocalDate to, LocalDate today) {
        long count = ChronoUnit.DAYS.between(from, to) + 1;
        checkLimit(count, PeriodGranularity.DAY);

        List<PeriodBucket> buckets = new ArrayList<>((int) count);
        LocalDate current = from;
        while (!current.isAfter(to)) {
            boolean partial = current.equals(today);
            buckets.add(new PeriodBucket(current, current, current.format(DAY_FORMAT), partial));
            current = current.plusDays(1);
        }
        return buckets;
    }

    private List<PeriodBucket> buildWeekBuckets(LocalDate from, LocalDate to, LocalDate today) {
        LocalDate firstWeek = from.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate lastWeek = to.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        long count = ChronoUnit.WEEKS.between(firstWeek, lastWeek) + 1;
        checkLimit(count, PeriodGranularity.WEEK);

        List<PeriodBucket> buckets = new ArrayList<>((int) count);
        LocalDate weekStart = firstWeek;
        while (!weekStart.isAfter(lastWeek)) {
            LocalDate weekEnd = weekStart.plusDays(6);
            boolean cutAtStart = weekStart.isBefore(from);
            boolean cutAtEnd = weekEnd.isAfter(to) || (!weekStart.isAfter(today) && !weekEnd.isBefore(today));
            String label = "Week of " + weekStart.format(DAY_FORMAT);
            buckets.add(new PeriodBucket(weekStart, weekEnd, label, cutAtStart || cutAtEnd));
            weekStart = weekStart.plusWeeks(1);
        }
        return buckets;
    }

    private List<PeriodBucket> buildMonthBuckets(LocalDate from, LocalDate to, LocalDate today) {
        LocalDate firstMonth = from.withDayOfMonth(1);
        LocalDate lastMonth = to.withDayOfMonth(1);
        long count = ChronoUnit.MONTHS.between(firstMonth, lastMonth) + 1;
        checkLimit(count, PeriodGranularity.MONTH);

        List<PeriodBucket> buckets = new ArrayList<>((int) count);
        LocalDate monthStart = firstMonth;
        while (!monthStart.isAfter(lastMonth)) {
            LocalDate monthEnd = monthStart.withDayOfMonth(monthStart.lengthOfMonth());
            boolean cutAtStart = monthStart.isBefore(from);
            boolean cutAtEnd = monthEnd.isAfter(to) || (!monthStart.isAfter(today) && !monthEnd.isBefore(today));
            String label = monthStart.format(MONTH_FORMAT);
            buckets.add(new PeriodBucket(monthStart, monthEnd, label, cutAtStart || cutAtEnd));
            monthStart = monthStart.plusMonths(1);
        }
        return buckets;
    }

    private void checkLimit(long count, PeriodGranularity granularity) {
        if (count > granularity.maxBuckets()) {
            String unit = switch (granularity) {
                case DAY -> "days";
                case WEEK -> "weeks";
                case MONTH -> "months";
            };
            throw new BadRequestException(
                    "TREND_RANGE_TOO_LARGE",
                    "Selected date range spans " + count + " " + unit + ", exceeding the limit of "
                            + granularity.maxBuckets() + " " + unit + ". Narrow the date range or switch granularity."
            );
        }
    }
}
