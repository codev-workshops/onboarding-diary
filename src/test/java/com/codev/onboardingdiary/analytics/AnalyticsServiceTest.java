package com.codev.onboardingdiary.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.codev.onboardingdiary.analytics.AnalyticsDtos.Granularity;
import com.codev.onboardingdiary.analytics.AnalyticsDtos.Period;
import com.codev.onboardingdiary.common.ApiException;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AnalyticsServiceTest {

    @Test
    void weeklyPeriodsAreIsoWeeksClampedToRange() {
        List<Period> periods = AnalyticsService.periods(LocalDate.of(2026, 12, 30), LocalDate.of(2027, 1, 6), Granularity.WEEK);
        assertThat(periods).extracting(Period::x).containsExactly("2026-W53", "2027-W01");
        assertThat(periods.get(0).start()).isEqualTo(LocalDate.of(2026, 12, 30));
        assertThat(periods.get(1).end()).isEqualTo(LocalDate.of(2027, 1, 6));
        assertThat(AnalyticsService.key(LocalDate.of(2027, 1, 3), Granularity.WEEK)).isEqualTo("2026-W53");
        assertThat(AnalyticsService.periods(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 3), Granularity.DAY))
                .extracting(Period::x).containsExactly("2026-01-01", "2026-01-02", "2026-01-03");
    }

    @Test
    void granularityParsing() {
        assertThat(AnalyticsService.parseGranularity(null)).isEqualTo(Granularity.WEEK);
        assertThat(AnalyticsService.parseGranularity(" Day ")).isEqualTo(Granularity.DAY);
        assertThatThrownBy(() -> AnalyticsService.parseGranularity("hour")).isInstanceOf(ApiException.class);
    }

    @Test
    void topTagsGroupsTheRest() {
        Map<String, Long> minutes = new HashMap<>();
        for (int i = 0; i < 10; i++) {
            minutes.put("tag" + i, (long) (i + 1) * 10);
        }
        var top = AnalyticsService.topTags(minutes);
        assertThat(top).hasSize(AnalyticsService.TOP_TAGS + 1);
        assertThat(top.get(0).x()).isEqualTo("tag9");
        assertThat(top.get(top.size() - 1).x()).isEqualTo(AnalyticsService.OTHER_TAGS);
        assertThat(top.get(top.size() - 1).y()).isEqualTo(30);
    }
}
