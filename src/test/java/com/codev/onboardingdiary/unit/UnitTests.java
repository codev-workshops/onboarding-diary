package com.codev.onboardingdiary.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.codev.onboardingdiary.common.ApiException;
import com.codev.onboardingdiary.common.CsvSafe;
import com.codev.onboardingdiary.common.FieldErrors;
import com.codev.onboardingdiary.common.TagUtils;
import com.codev.onboardingdiary.config.AppProperties;
import com.codev.onboardingdiary.entry.ActivityService;
import com.codev.onboardingdiary.report.ReportFormat;
import com.codev.onboardingdiary.report.ReportSection;
import com.codev.onboardingdiary.security.LoginThrottle;
import com.codev.onboardingdiary.user.PasswordPolicy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class UnitTests {

    @Test
    void tagsAreNormalisedAndValidated() {
        assertThat(TagUtils.normalize(List.of(" Java ", "java", "build-tools", ""))).isEqualTo("java,build-tools");
        assertThat(TagUtils.normalize(null)).isNull();
        assertThat(TagUtils.toList("a,b")).containsExactly("a", "b");
        assertThat(TagUtils.toList(null)).isEmpty();
        assertThatThrownBy(() -> TagUtils.normalize(List.of("bad tag"))).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> TagUtils.normalize(IntStream.range(0, 11).mapToObj(i -> "t" + i).toList()))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> TagUtils.normalize(List.of("x".repeat(31)))).isInstanceOf(ApiException.class);
    }

    @Test
    void csvCellsAreFormulaSafe() {
        assertThat(CsvSafe.cell("=1+1")).isEqualTo("'=1+1");
        assertThat(CsvSafe.cell("+x")).isEqualTo("'+x");
        assertThat(CsvSafe.cell("-x")).isEqualTo("'-x");
        assertThat(CsvSafe.cell("@x")).isEqualTo("'@x");
        assertThat(CsvSafe.cell("\tx")).isEqualTo("'\tx");
        assertThat(CsvSafe.cell("normal")).isEqualTo("normal");
        assertThat(CsvSafe.cell(null)).isEmpty();
    }

    @Test
    void passwordPolicy() {
        FieldErrors ok = new FieldErrors();
        PasswordPolicy.check(ok, "p", "Welcome123", "bob");
        ok.throwIfAny();
        for (String bad : List.of("short1", "lettersonly", "12345678", "x".repeat(70) + "123")) {
            FieldErrors errors = new FieldErrors();
            PasswordPolicy.check(errors, "p", bad, "bob");
            assertThatThrownBy(errors::throwIfAny).isInstanceOf(ApiException.class);
        }
        FieldErrors same = new FieldErrors();
        PasswordPolicy.check(same, "p", "alice1234", "ALICE1234");
        assertThatThrownBy(same::throwIfAny).isInstanceOf(ApiException.class);
    }

    @Test
    void workingDaysAndOnboardingDay() {
        LocalDate friday = LocalDate.of(2026, 11, 27);
        assertThat(ActivityService.workingDaysSince(friday, friday.plusDays(3))).isEqualTo(1);
        assertThat(ActivityService.workingDaysSince(friday, friday.plusDays(5))).isEqualTo(3);
        assertThat(ActivityService.workingDaysSince(friday, friday)).isZero();
    }

    @Test
    void reportParameterParsing() {
        assertThat(ReportFormat.parse("Pdf")).isEqualTo(ReportFormat.PDF);
        assertThatThrownBy(() -> ReportFormat.parse(null)).isInstanceOf(ApiException.class);
        assertThat(ReportSection.parse(null)).isEqualTo(EnumSet.allOf(ReportSection.class));
        assertThat(ReportSection.parse("tasks, notes")).containsExactly(ReportSection.TASKS, ReportSection.NOTES);
        assertThatThrownBy(() -> ReportSection.parse(",")).isInstanceOf(ApiException.class);
    }

    static final class MutableClock extends Clock {
        Instant now = Instant.parse("2026-11-28T10:00:00Z");

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @Test
    void loginThrottleBlocksPairThenExpires() {
        MutableClock clock = new MutableClock();
        AppProperties props = new AppProperties("UTC", null, null, false, new AppProperties.LoginThrottle(3, 5, 10, 15));
        LoginThrottle throttle = new LoginThrottle(props, clock);
        for (int i = 0; i < 3; i++) {
            assertThat(throttle.isBlocked("Bob", "1.1.1.1")).isFalse();
            throttle.recordFailure("bob", "1.1.1.1");
        }
        assertThat(throttle.isBlocked("BOB", "1.1.1.1")).isTrue();
        assertThat(throttle.isBlocked("bob", "2.2.2.2")).isFalse();
        assertThat(throttle.isBlocked("alice", "1.1.1.1")).isFalse();
        clock.now = clock.now.plus(Duration.ofMinutes(6));
        assertThat(throttle.isBlocked("bob", "1.1.1.1")).isFalse();
        throttle.recordFailure("bob", "1.1.1.1");
        throttle.recordSuccess("bob", "1.1.1.1");
        assertThat(throttle.isBlocked("bob", "1.1.1.1")).isFalse();
        clock.now = clock.now.plus(Duration.ofMinutes(20));
        Collections.nCopies(10, "x").forEach(x -> throttle.recordFailure("u" + System.nanoTime(), "3.3.3.3"));
        assertThat(throttle.isBlocked("anyone", "3.3.3.3")).isTrue();
        clock.now = clock.now.plus(Duration.ofMinutes(16));
        assertThat(throttle.isBlocked("anyone", "3.3.3.3")).isFalse();
    }

    @Test
    void loginThrottleForgetsExpiredEntries() {
        MutableClock clock = new MutableClock();
        AppProperties props = new AppProperties("UTC", null, null, false, new AppProperties.LoginThrottle(3, 5, 10, 15));
        LoginThrottle throttle = new LoginThrottle(props, clock);
        IntStream.range(0, 50).forEach(i -> throttle.recordFailure("ghost" + i, "10.0.0." + i));
        assertThat(throttle.trackedKeys()).isEqualTo(100);
        clock.now = clock.now.plus(Duration.ofMinutes(16));
        throttle.recordFailure("new", "9.9.9.9");
        assertThat(throttle.trackedKeys()).isEqualTo(52);
        clock.now = clock.now.plus(Duration.ofHours(24));
        throttle.recordFailure("new2", "9.9.9.8");
        assertThat(throttle.trackedKeys()).isEqualTo(2);
    }

    @Test
    void loginThrottleCountsFailuresAcrossPauses() {
        MutableClock clock = new MutableClock();
        AppProperties props = new AppProperties("UTC", null, null, false, new AppProperties.LoginThrottle(3, 5, 10, 15));
        LoginThrottle throttle = new LoginThrottle(props, clock);
        for (int i = 0; i < 3; i++) {
            throttle.recordFailure("bob", "1.1.1.1");
            clock.now = clock.now.plus(Duration.ofMinutes(30));
        }
        clock.now = clock.now.minus(Duration.ofMinutes(30));
        assertThat(throttle.isBlocked("bob", "1.1.1.1")).isTrue();
    }
}
