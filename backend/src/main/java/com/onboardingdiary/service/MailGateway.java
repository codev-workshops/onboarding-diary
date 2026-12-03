package com.onboardingdiary.service;

import com.onboardingdiary.config.MailProperties;
import com.onboardingdiary.domain.AdminNotificationType;
import com.onboardingdiary.exception.ApiException;
import java.io.UnsupportedEncodingException;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * The single path for all outgoing email (ADR-24). {@link #sendNow} runs inside the caller's transaction behind
 * a 3-permit bulkhead (ADR-23); {@link #sendAfterCommit} hands delivery to {@code mailExecutor} after commit.
 * Every failure records an {@code EMAIL_DELIVERY_FAILURE} notification with a secret-free description.
 */
@Slf4j
@Service
public class MailGateway {

    public static final String EMAIL_DELIVERY_FAILED = "EMAIL_DELIVERY_FAILED";
    static final int SEND_PERMITS = 3;
    static final long PERMIT_WAIT_MS = 2_000;

    private final SmtpTransport transport;
    private final MailProperties properties;
    private final SmtpHealthMonitor healthMonitor;
    private final AdminNotificationService notificationService;
    private final ApplicationEventPublisher eventPublisher;
    private final Executor mailExecutor;
    private final Semaphore permits = new Semaphore(SEND_PERMITS, true);

    public MailGateway(
            SmtpTransport transport,
            MailProperties properties,
            SmtpHealthMonitor healthMonitor,
            AdminNotificationService notificationService,
            ApplicationEventPublisher eventPublisher,
            @Qualifier("mailExecutor") Executor mailExecutor
    ) {
        this.transport = transport;
        this.properties = properties;
        this.healthMonitor = healthMonitor;
        this.notificationService = notificationService;
        this.eventPublisher = eventPublisher;
        this.mailExecutor = mailExecutor;
    }

    public boolean isConfigured() {
        return transport.isConfigured();
    }

    /**
     * Sends synchronously. On any failure records a notification and throws
     * {@code 503 EMAIL_DELIVERY_FAILED} carrying {@code userMessage}.
     */
    public void sendNow(OutgoingMail mail, String userMessage) {
        if (!transport.isConfigured()) {
            throw failure(mail, "SMTP is not configured", userMessage);
        }
        if (!healthMonitor.probeIfDown()) {
            throw failure(mail, "SMTP server unreachable (latest connectivity check failed)", userMessage);
        }
        boolean acquired;
        try {
            acquired = permits.tryAcquire(PERMIT_WAIT_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw failure(mail, "interrupted while waiting for a mail slot", userMessage);
        }
        if (!acquired) {
            throw failure(mail, "too many concurrent emails (mail slots busy)", userMessage);
        }
        try {
            deliver(mail);
        } catch (RuntimeException ex) {
            throw failure(mail, transport.describeFailure(ex), userMessage);
        } finally {
            permits.release();
        }
    }

    /** Queues delivery for after the current transaction commits (immediately when none is active). */
    public void sendAfterCommit(OutgoingMail mail) {
        eventPublisher.publishEvent(new MailDispatchEvent(mail));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onMailDispatch(MailDispatchEvent event) {
        OutgoingMail mail = event.mail();
        try {
            mailExecutor.execute(() -> deliverInBackground(mail));
        } catch (RejectedExecutionException ex) {
            recordFailure(mail, "mail queue full; message dropped");
        }
    }

    int availablePermits() {
        return permits.availablePermits();
    }

    private void deliverInBackground(OutgoingMail mail) {
        try {
            if (!transport.isConfigured()) {
                recordFailure(mail, "SMTP is not configured");
                return;
            }
            if (!healthMonitor.probeIfDown()) {
                recordFailure(mail, "SMTP server unreachable (latest connectivity check failed)");
                return;
            }
            deliver(mail);
        } catch (RuntimeException ex) {
            recordFailure(mail, transport.describeFailure(ex));
        }
    }

    private void deliver(OutgoingMail mail) {
        transport.send(mimeMessage -> {
            boolean multipart = mail.htmlBody() != null;
            MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, multipart, "UTF-8");
            try {
                helper.setFrom(properties.getFromAddress().trim(), properties.getFromName());
            } catch (UnsupportedEncodingException ex) {
                helper.setFrom(properties.getFromAddress().trim());
            }
            helper.setTo(mail.to());
            helper.setSubject(mail.subject());
            if (multipart) {
                helper.setText(mail.textBody(), mail.htmlBody());
            } else {
                helper.setText(mail.textBody(), false);
            }
        });
        log.info("Sent {} to {}", mail.purpose(), mail.to());
    }

    private ApiException failure(OutgoingMail mail, String reason, String userMessage) {
        recordFailure(mail, reason);
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, EMAIL_DELIVERY_FAILED, userMessage);
    }

    private void recordFailure(OutgoingMail mail, String reason) {
        log.warn("{} to {} via {} failed: {}", mail.purpose(), mail.to(), transport.endpoint(), reason);
        notificationService.recordSafely(
                AdminNotificationType.EMAIL_DELIVERY_FAILURE,
                mail.purpose() + " to " + mail.to() + " via " + transport.endpoint() + " failed: " + reason);
    }

    public record MailDispatchEvent(OutgoingMail mail) {
    }
}
