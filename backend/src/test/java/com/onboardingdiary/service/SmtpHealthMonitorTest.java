package com.onboardingdiary.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.onboardingdiary.config.BusinessTime;
import com.onboardingdiary.domain.AdminNotificationType;
import jakarta.mail.MessagingException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.mail.javamail.JavaMailSenderImpl;

class SmtpHealthMonitorTest {

    private final AdminNotificationService notifications = mock(AdminNotificationService.class);
    private final MutableClock clock = new MutableClock(Instant.parse("2026-06-01T10:00:00Z"));
    private final AtomicBoolean reachable = new AtomicBoolean(true);
    private final AtomicInteger probes = new AtomicInteger();
    private final SmtpTransport transport = new SmtpTransport(sender()) {
        @Override
        public void testConnection() throws MessagingException {
            probes.incrementAndGet();
            if (!reachable.get()) {
                throw new MessagingException("Connection refused");
            }
        }
    };
    private final SmtpHealthMonitor monitor =
            new SmtpHealthMonitor(transport, notifications, new BusinessTime(clock, ZoneOffset.UTC));

    @Test
    void startsUnknownThenTracksResultsAndTimes() {
        assertThat(monitor.currentStatus().status()).isEqualTo(SmtpStatus.State.UNKNOWN);
        monitor.scheduledCheck();
        assertThat(monitor.currentStatus().status()).isEqualTo(SmtpStatus.State.OK);
        assertThat(monitor.currentStatus().lastCheckedAt()).isEqualTo(clock.instant());
    }

    @Test
    void firstCheckFailingFromUnknownNotifiesOnce() {
        reachable.set(false);
        monitor.check();
        clock.advance(Duration.ofMinutes(15));
        monitor.check();
        SmtpStatus status = monitor.currentStatus();
        assertThat(status.status()).isEqualTo(SmtpStatus.State.FAILED);
        assertThat(status.message()).isEqualTo("MessagingException: Connection refused");
        assertThat(status.lastCheckedAt()).isEqualTo(clock.instant());
        verify(notifications, times(1)).recordSafely(eq(AdminNotificationType.SMTP_CONNECTIVITY_FAILURE), any());
    }

    @Test
    void probeIfDownReprobesAtMostOncePerMinute() {
        assertThat(monitor.probeIfDown()).isTrue();
        assertThat(probes.get()).isZero();

        reachable.set(false);
        monitor.check();
        assertThat(probes.get()).isEqualTo(1);

        clock.advance(Duration.ofSeconds(59));
        assertThat(monitor.probeIfDown()).isFalse();
        assertThat(probes.get()).isEqualTo(1);

        clock.advance(Duration.ofSeconds(1));
        reachable.set(true);
        assertThat(monitor.probeIfDown()).isTrue();
        assertThat(probes.get()).isEqualTo(2);
        assertThat(monitor.currentStatus().status()).isEqualTo(SmtpStatus.State.OK);
    }

    @Test
    void notConfiguredNeverChecksAndReportsNoStatus() {
        SmtpHealthMonitor unconfigured = new SmtpHealthMonitor(
                new SmtpTransport(null), notifications, new BusinessTime(clock, ZoneOffset.UTC));
        unconfigured.scheduledCheck();
        assertThat(unconfigured.isConfigured()).isFalse();
        assertThat(unconfigured.currentStatus()).isNull();
        assertThat(unconfigured.check()).isNull();
        verifyNoInteractions(notifications);
    }

    @Test
    void unexpectedRuntimeErrorIsTreatedAsFailureAndNeverPropagates() {
        SmtpTransport broken = new SmtpTransport(sender()) {
            @Override
            public void testConnection() {
                throw new IllegalStateException("boom");
            }
        };
        SmtpHealthMonitor m = new SmtpHealthMonitor(broken, notifications, new BusinessTime(clock, ZoneOffset.UTC));
        m.scheduledCheck();
        assertThat(m.currentStatus().failed()).isTrue();
    }

    private static JavaMailSenderImpl sender() {
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost("smtp.example.com");
        sender.setPort(587);
        return sender;
    }

    static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration d) {
            now = now.plus(d);
        }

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
}
