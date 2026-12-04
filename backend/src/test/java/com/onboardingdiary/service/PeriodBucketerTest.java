package com.onboardingdiary.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.onboardingdiary.dto.DashboardAnalyticsDtos.PeriodGranularity;
import com.onboardingdiary.exception.BadRequestException;
import com.onboardingdiary.service.PeriodBucketer.PeriodBucket;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

class PeriodBucketerTest {

    private final PeriodBucketer bucketer = new PeriodBucketer();

    @Test
    void isoWeekAcrossYearEndStartsOnMonday() {
        // 2025-12-29 is Monday; 2026-01-01 is Thursday; 2026-01-04 is Sunday.
        LocalDate from = LocalDate.of(2025, 12, 29);
        LocalDate to = LocalDate.of(2026, 1, 11);
        LocalDate today = LocalDate.of(2026, 2, 1);

        List<PeriodBucket> buckets = bucketer.buildBuckets(from, to, today, PeriodGranularity.WEEK);
        assertThat(buckets).hasSize(2);
        assertThat(buckets.get(0).periodStart()).isEqualTo(LocalDate.of(2025, 12, 29));
        assertThat(buckets.get(0).periodEnd()).isEqualTo(LocalDate.of(2026, 1, 4));
        assertThat(buckets.get(0).label()).isEqualTo("Week of 29 Dec");
        assertThat(buckets.get(0).partial()).isFalse();

        assertThat(buckets.get(1).periodStart()).isEqualTo(LocalDate.of(2026, 1, 5));
        assertThat(buckets.get(1).periodEnd()).isEqualTo(LocalDate.of(2026, 1, 11));
        assertThat(buckets.get(1).label()).isEqualTo("Week of 5 Jan");
        assertThat(buckets.get(1).partial()).isFalse();

        // Jan 1 2026 maps into the Week of 29 Dec bucket
        assertThat(bucketer.bucketKey(LocalDate.of(2026, 1, 1), PeriodGranularity.WEEK))
                .isEqualTo(LocalDate.of(2025, 12, 29));
    }

    @Test
    void dstSpringForwardAndFallBackBucketInBusinessZone() {
        ZoneId newYork = ZoneId.of("America/New_York");
        // Spring forward: 2026-03-08 02:00 jumps to 03:00.
        // 2026-03-08 23:30 EDT is 2026-03-09 03:30 UTC, still 2026-03-08 in New York.
        Instant lateSpringDay = ZonedDateTime.of(2026, 3, 8, 23, 30, 0, 0, newYork).toInstant();
        assertThat(bucketer.bucketKey(lateSpringDay, newYork, PeriodGranularity.DAY))
                .isEqualTo(LocalDate.of(2026, 3, 8));

        // Fall back: 2026-11-01 01:30 repeats (25-hour day).
        Instant start = bucketer.rangeStartInstant(LocalDate.of(2026, 11, 1), newYork);
        Instant end = bucketer.rangeEndExclusiveInstant(LocalDate.of(2026, 11, 1), newYork);
        assertThat(java.time.Duration.between(start, end).toHours()).isEqualTo(25);
        assertThat(bucketer.bucketKey(end.minusSeconds(1), newYork, PeriodGranularity.DAY))
                .isEqualTo(LocalDate.of(2026, 11, 1));
    }

    @Test
    void marksPartialStartAndEndPeriods() {
        LocalDate from = LocalDate.of(2026, 3, 10);
        LocalDate to = LocalDate.of(2026, 5, 15);
        LocalDate today = LocalDate.of(2026, 5, 15);

        List<PeriodBucket> months = bucketer.buildBuckets(from, to, today, PeriodGranularity.MONTH);
        assertThat(months).hasSize(3);
        assertThat(months.get(0).label()).isEqualTo("Mar 2026");
        assertThat(months.get(0).partial()).isTrue(); // cut at start
        assertThat(months.get(1).label()).isEqualTo("Apr 2026");
        assertThat(months.get(1).partial()).isFalse();
        assertThat(months.get(2).label()).isEqualTo("May 2026");
        assertThat(months.get(2).partial()).isTrue(); // cut at end / current month
    }

    @Test
    void enforcesGranularityLimits() {
        LocalDate today = LocalDate.of(2026, 12, 4);

        // DAY: 92 allowed, 93 rejected
        assertThat(bucketer.buildBuckets(today.minusDays(91), today, today, PeriodGranularity.DAY)).hasSize(92);
        assertThatThrownBy(() -> bucketer.buildBuckets(today.minusDays(92), today, today, PeriodGranularity.DAY))
                .isInstanceOf(BadRequestException.class)
                .hasFieldOrPropertyWithValue("code", "TREND_RANGE_TOO_LARGE");

        // WEEK: 104 allowed, 105 rejected
        LocalDate monday = LocalDate.of(2026, 11, 30);
        assertThat(bucketer.buildBuckets(monday.minusWeeks(103), monday, today, PeriodGranularity.WEEK)).hasSize(104);
        assertThatThrownBy(() -> bucketer.buildBuckets(monday.minusWeeks(104), monday, today, PeriodGranularity.WEEK))
                .isInstanceOf(BadRequestException.class)
                .hasFieldOrPropertyWithValue("code", "TREND_RANGE_TOO_LARGE");

        // MONTH: 60 allowed, 61 rejected
        LocalDate monthStart = LocalDate.of(2026, 12, 1);
        assertThat(bucketer.buildBuckets(monthStart.minusMonths(59), monthStart, today, PeriodGranularity.MONTH))
                .hasSize(60);
        assertThatThrownBy(() -> bucketer.buildBuckets(
                monthStart.minusMonths(60), monthStart, today, PeriodGranularity.MONTH))
                .isInstanceOf(BadRequestException.class)
                .hasFieldOrPropertyWithValue("code", "TREND_RANGE_TOO_LARGE");
    }
}
