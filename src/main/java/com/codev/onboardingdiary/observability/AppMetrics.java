package com.codev.onboardingdiary.observability;

import com.codev.onboardingdiary.report.ReportFormat;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.Locale;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;

/** Business metrics, registered up front so every series is visible (at 0) in /actuator/metrics. */
@Component
public class AppMetrics {

    public static final String LOGINS = "onboarding.auth.logins";
    public static final String ENTRIES_CREATED = "onboarding.entries.created";
    public static final String REPORTS_EXPORTED = "onboarding.reports.exported";
    public static final String SEARCH_DURATION = "onboarding.search.duration";

    public enum LoginOutcome { SUCCESS, FAILURE, THROTTLED }

    public enum EntryType { TASK, ISSUE, FEEDBACK, NOTE }

    public enum ReportScope { RECRUIT, TEAM }

    private final MeterRegistry registry;
    private final Timer searchTimer;

    public AppMetrics(MeterRegistry registry) {
        this.registry = registry;
        for (LoginOutcome outcome : LoginOutcome.values()) {
            loginCounter(outcome);
        }
        for (EntryType type : EntryType.values()) {
            entryCounter(type);
        }
        for (ReportFormat format : ReportFormat.values()) {
            for (ReportScope scope : ReportScope.values()) {
                reportCounter(format, scope);
            }
        }
        this.searchTimer = Timer.builder(SEARCH_DURATION)
                .description("Global cross-category search latency")
                .publishPercentiles(0.5, 0.95, 0.99)
                .register(registry);
    }

    public void login(LoginOutcome outcome) {
        loginCounter(outcome).increment();
    }

    public void entryCreated(EntryType type) {
        entryCounter(type).increment();
    }

    public void reportExported(ReportFormat format, ReportScope scope) {
        reportCounter(format, scope).increment();
    }

    public <T> T timeSearch(Supplier<T> search) {
        return searchTimer.record(search);
    }

    private Counter loginCounter(LoginOutcome outcome) {
        return Counter.builder(LOGINS).description("Login attempts by outcome")
                .tag("outcome", lower(outcome)).register(registry);
    }

    private Counter entryCounter(EntryType type) {
        return Counter.builder(ENTRIES_CREATED).description("Diary entries created by type")
                .tag("type", lower(type)).register(registry);
    }

    private Counter reportCounter(ReportFormat format, ReportScope scope) {
        return Counter.builder(REPORTS_EXPORTED).description("Reports exported by format and scope")
                .tag("format", lower(format)).tag("scope", lower(scope)).register(registry);
    }

    private static String lower(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }
}
