package com.onboardingdiary.config;

import java.time.Clock;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.auditing.DateTimeProvider;

@Configuration
public class TimeConfig {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    public BusinessTime businessTime(
            Clock clock,
            @Value("${app.business-time-zone:UTC}") String zone
    ) {
        ZoneId zoneId;
        try {
            zoneId = ZoneId.of(zone.trim());
        } catch (RuntimeException ex) {
            throw new IllegalStateException(
                    "app.business-time-zone (APP_BUSINESS_TIME_ZONE) must be a valid time zone ID, got: " + zone, ex);
        }
        return new BusinessTime(clock, zoneId);
    }

    @Bean
    public DateTimeProvider auditingDateTimeProvider(Clock clock) {
        return () -> Optional.of(clock.instant().truncatedTo(ChronoUnit.MICROS));
    }
}
