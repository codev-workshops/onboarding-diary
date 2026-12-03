package com.onboardingdiary.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.onboardingdiary.config.BusinessTime;
import com.onboardingdiary.config.MailProperties;
import com.onboardingdiary.domain.AdminNotificationType;
import com.onboardingdiary.exception.ApiException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessagePreparator;

class MailGatewayBulkheadTest {

    private final AdminNotificationService notifications = mock(AdminNotificationService.class);
    private final BusinessTime time = new BusinessTime(
            Clock.fixed(Instant.parse("2026-06-01T10:00:00Z"), ZoneOffset.UTC), ZoneOffset.UTC);

    @Test
    void fourthConcurrentSendFailsFastAfterTwoSecondWait() throws Exception {
        CountDownLatch inSend = new CountDownLatch(MailGateway.SEND_PERMITS);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger delivered = new AtomicInteger();
        SmtpTransport transport = new StubTransport() {
            @Override
            public void send(MimeMessagePreparator preparator) {
                inSend.countDown();
                try {
                    release.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
                delivered.incrementAndGet();
            }
        };
        MailGateway gateway = gateway(transport, Runnable::run);

        List<Thread> threads = new ArrayList<>();
        for (int i = 0; i < MailGateway.SEND_PERMITS; i++) {
            Thread t = new Thread(() -> gateway.sendNow(mail(), "busy"));
            t.start();
            threads.add(t);
        }
        assertThat(inSend.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(gateway.availablePermits()).isZero();

        long start = System.nanoTime();
        assertThatThrownBy(() -> gateway.sendNow(mail(), "Try again later."))
                .isInstanceOfSatisfying(ApiException.class, ex -> {
                    assertThat(ex.getCode()).isEqualTo("EMAIL_DELIVERY_FAILED");
                    assertThat(ex.getMessage()).isEqualTo("Try again later.");
                });
        long waitedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
        assertThat(waitedMs).isBetween(1_900L, 5_000L);
        verify(notifications).recordSafely(eq(AdminNotificationType.EMAIL_DELIVERY_FAILURE), contains("mail slots busy"));

        release.countDown();
        for (Thread t : threads) {
            t.join(5_000);
        }
        assertThat(delivered.get()).isEqualTo(MailGateway.SEND_PERMITS);
        assertThat(gateway.availablePermits()).isEqualTo(MailGateway.SEND_PERMITS);
    }

    @Test
    void sendExceptionReleasesPermitAndRecordsSecretFreeReason() {
        SmtpTransport transport = new StubTransport() {
            @Override
            public void send(MimeMessagePreparator preparator) {
                throw new MailSendException("535 Authentication failed");
            }
        };
        MailGateway gateway = gateway(transport, Runnable::run);

        assertThatThrownBy(() -> gateway.sendNow(mail(), "msg")).isInstanceOf(ApiException.class);
        assertThat(gateway.availablePermits()).isEqualTo(MailGateway.SEND_PERMITS);
        verify(notifications).recordSafely(eq(AdminNotificationType.EMAIL_DELIVERY_FAILURE),
                contains("Verification email to user@example.com via smtp.example.com:587 failed: MailSendException: 535 Authentication failed"));
    }

    @Test
    void notConfiguredSendNowFailsWithoutContactingServer() {
        MailGateway gateway = gateway(new SmtpTransport(null), Runnable::run);
        assertThat(gateway.isConfigured()).isFalse();
        assertThatThrownBy(() -> gateway.sendNow(mail(), "msg"))
                .isInstanceOfSatisfying(ApiException.class, ex -> assertThat(ex.getCode()).isEqualTo("EMAIL_DELIVERY_FAILED"));
        verify(notifications).recordSafely(eq(AdminNotificationType.EMAIL_DELIVERY_FAILURE), contains("SMTP is not configured"));
    }

    @Test
    void fullMailQueueDropsMessageAndRecordsNotification() {
        MailGateway gateway = gateway(new StubTransport(), command -> {
            throw new RejectedExecutionException("queue full");
        });
        gateway.onMailDispatch(new MailGateway.MailDispatchEvent(mail()));
        verify(notifications).recordSafely(eq(AdminNotificationType.EMAIL_DELIVERY_FAILURE), contains("mail queue full"));
    }

    @Test
    void backgroundSendFailureIsRecordedNotThrown() {
        SmtpTransport transport = new StubTransport() {
            @Override
            public void send(MimeMessagePreparator preparator) {
                throw new MailSendException("connection refused");
            }
        };
        MailGateway gateway = gateway(transport, Runnable::run);
        gateway.onMailDispatch(new MailGateway.MailDispatchEvent(mail()));
        verify(notifications).recordSafely(eq(AdminNotificationType.EMAIL_DELIVERY_FAILURE), contains("connection refused"));
    }

    @Test
    void backgroundSendSucceedsWithoutNotification() {
        AtomicInteger delivered = new AtomicInteger();
        SmtpTransport transport = new StubTransport() {
            @Override
            public void send(MimeMessagePreparator preparator) {
                delivered.incrementAndGet();
            }
        };
        gateway(transport, Runnable::run).onMailDispatch(new MailGateway.MailDispatchEvent(mail()));
        assertThat(delivered.get()).isEqualTo(1);
        verify(notifications, never()).recordSafely(eq(AdminNotificationType.EMAIL_DELIVERY_FAILURE), contains(""));
    }

    private MailGateway gateway(SmtpTransport transport, java.util.concurrent.Executor executor) {
        MailProperties properties = new MailProperties();
        properties.setHost("smtp.example.com");
        properties.setFromAddress("noreply@example.com");
        SmtpHealthMonitor monitor = new SmtpHealthMonitor(transport, notifications, time);
        return new MailGateway(transport, properties, monitor, notifications,
                mock(ApplicationEventPublisher.class), executor);
    }

    private static OutgoingMail mail() {
        return new OutgoingMail("user@example.com", "Subject", "Body", null, "Verification email");
    }

    private static class StubTransport extends SmtpTransport {
        StubTransport() {
            super(stubSender());
        }

        private static JavaMailSenderImpl stubSender() {
            JavaMailSenderImpl sender = new JavaMailSenderImpl();
            sender.setHost("smtp.example.com");
            sender.setPort(587);
            return sender;
        }

        @Override
        public void send(MimeMessagePreparator preparator) {
        }
    }
}
