package com.codev.onboardingdiary.entry;

import com.codev.onboardingdiary.common.FieldErrors;
import java.time.Clock;
import java.time.LocalDate;
import org.springframework.stereotype.Component;

/** Date rules shared by diary entries; "today" is evaluated in the configured application time zone. */
@Component
public class EntryRules {

    public static final int TASK_MAX_FUTURE_DAYS = 30;

    private final Clock clock;

    public EntryRules(Clock clock) {
        this.clock = clock;
    }

    public LocalDate today() {
        return LocalDate.now(clock);
    }

    public void notInFuture(FieldErrors errors, String field, LocalDate date) {
        if (date != null && date.isAfter(today())) {
            errors.add(field, "must not be in the future");
        }
    }

    public void notBeyondDays(FieldErrors errors, String field, LocalDate date, int days) {
        if (date != null && date.isAfter(today().plusDays(days))) {
            errors.add(field, "must not be more than " + days + " days in the future");
        }
    }
}
