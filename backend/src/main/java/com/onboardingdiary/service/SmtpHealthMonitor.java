package com.onboardingdiary.service;

import com.onboardingdiary.config.BusinessTime;
import com.onboardingdiary.domain.AdminNotificationType;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * In-process SMTP connectivity state (ADR-19). Checks at startup and every
 * {@code app.mail.health-check-interval}; records one notification per change to FAILED.
 */
@Slf4j
@Service
public class SmtpHealthMonitor {

    static final Duration ON_DEMAND_PROBE_INTERVAL = Duration.ofMinutes(1);

    private final SmtpTransport transport;
    private final AdminNotificationService notificationService;
    private final BusinessTime businessTime;
    private final AtomicReference<SmtpStatus> status = new AtomicReference<>(SmtpStatus.unknown());

    public SmtpHealthMonitor(
            SmtpTransport transport,
            AdminNotificationService notificationService,
            BusinessTime businessTime
    ) {
        this.transport = transport;
        this.notificationService = notificationService;
        this.businessTime = businessTime;
    }

    public boolean isConfigured() {
        return transport.isConfigured();
    }

    /** Latest result, or {@code null} when SMTP is not configured. */
    public SmtpStatus currentStatus() {
        return transport.isConfigured() ? status.get() : null;
    }

    @Scheduled(initialDelay = 0, fixedDelayString = "${app.mail.health-check-interval:PT15M}")
    public void scheduledCheck() {
        if (transport.isConfigured()) {
            check();
        }
    }

    /** Runs a connectivity test; never throws. */
    public synchronized SmtpStatus check() {
        if (!transport.isConfigured()) {
            return null;
        }
        SmtpStatus previous = status.get();
        SmtpStatus next;
        try {
            transport.testConnection();
            next = new SmtpStatus(SmtpStatus.State.OK, businessTime.now(), null);
            if (previous.failed()) {
                log.info("SMTP connectivity to {} recovered", transport.endpoint());
            }
        } catch (Exception ex) {
            String reason = transport.describeFailure(ex);
            next = new SmtpStatus(SmtpStatus.State.FAILED, businessTime.now(), reason);
            log.warn("SMTP connectivity check to {} failed: {}", transport.endpoint(), reason);
            if (!previous.failed()) {
                notificationService.recordSafely(
                        AdminNotificationType.SMTP_CONNECTIVITY_FAILURE,
                        "Cannot connect to SMTP server " + transport.endpoint() + " (" + reason + ")");
            }
        }
        status.set(next);
        return next;
    }

    /**
     * Called before a synchronous send (ADR-23). When the last check failed, re-probes at most once per
     * minute; returns {@code true} when the server is believed reachable.
     */
    public boolean probeIfDown() {
        SmtpStatus current = status.get();
        if (!current.failed()) {
            return true;
        }
        Instant last = current.lastCheckedAt();
        if (last != null && last.plus(ON_DEMAND_PROBE_INTERVAL).isAfter(businessTime.now())) {
            return false;
        }
        return !check().failed();
    }
}
