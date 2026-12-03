package com.onboardingdiary.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class BusinessTimeTest {

    private final TimeConfig config = new TimeConfig();

    @Test
    void todayUsesBusinessTimeZoneNotUtc() {
        Clock clock = Clock.fixed(Instant.parse("2026-03-01T20:30:00Z"), ZoneOffset.UTC);
        assertThat(config.businessTime(clock, "UTC").today()).isEqualTo(LocalDate.of(2026, 3, 1));
        assertThat(config.businessTime(clock, "Asia/Colombo").today()).isEqualTo(LocalDate.of(2026, 3, 2));
        assertThat(config.businessTime(clock, " America/New_York ").zone()).isEqualTo(ZoneId.of("America/New_York"));
    }

    @Test
    void nowIsTruncatedToMillisFromInjectedClock() {
        Clock clock = Clock.fixed(Instant.parse("2026-03-01T20:30:00.123456789Z"), ZoneOffset.UTC);
        BusinessTime time = config.businessTime(clock, "UTC");
        assertThat(time.now()).isEqualTo(Instant.parse("2026-03-01T20:30:00.123Z"));
        assertThat(time.clock()).isSameAs(clock);
    }

    @Test
    void invalidZoneFailsStartupWithClearMessage() {
        assertThatThrownBy(() -> config.businessTime(Clock.systemUTC(), "Mars/Olympus"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("APP_BUSINESS_TIME_ZONE");
    }

    @Test
    void auditingProviderReadsInjectedClock() {
        Clock clock = Clock.fixed(Instant.parse("2026-03-01T20:30:00.1234567Z"), ZoneOffset.UTC);
        assertThat(config.auditingDateTimeProvider(clock).getNow())
                .contains(Instant.parse("2026-03-01T20:30:00.123456Z"));
    }
}
