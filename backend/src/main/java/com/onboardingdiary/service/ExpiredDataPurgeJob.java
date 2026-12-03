package com.onboardingdiary.service;

import com.onboardingdiary.config.BusinessTime;
import jakarta.annotation.PostConstruct;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** The single cleanup job (Section 21.2): startup plus every {@code app.cleanup.interval}, one transaction per step. */
@Slf4j
@Service
public class ExpiredDataPurgeJob {

    private final List<PurgeStep> steps;
    private final BusinessTime businessTime;
    private final TransactionTemplate transactionTemplate;
    private final Duration interval;

    public ExpiredDataPurgeJob(
            List<PurgeStep> steps,
            BusinessTime businessTime,
            PlatformTransactionManager transactionManager,
            @Value("${app.cleanup.interval:PT15M}") Duration interval
    ) {
        this.steps = List.copyOf(steps);
        this.businessTime = businessTime;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.transactionTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.interval = interval;
    }

    @PostConstruct
    void validateInterval() {
        if (interval == null || interval.compareTo(Duration.ofMinutes(1)) < 0) {
            throw new IllegalStateException("app.cleanup.interval (APP_CLEANUP_INTERVAL) must be at least PT1M.");
        }
    }

    @Scheduled(initialDelay = 0, fixedDelayString = "${app.cleanup.interval:PT15M}")
    public void scheduledRun() {
        run();
    }

    /** Runs every step; a failing step is logged and does not stop the others. Never throws. */
    public Map<String, Integer> run() {
        Instant now = businessTime.now();
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (PurgeStep step : steps) {
            try {
                Integer affected = transactionTemplate.execute(status -> step.purge(now));
                counts.put(step.name(), affected == null ? 0 : affected);
            } catch (RuntimeException ex) {
                counts.put(step.name(), -1);
                log.error("Expired data purge step {} failed: {}", step.name(), MailErrors.reason(ex));
            }
        }
        String summary = counts.isEmpty()
                ? "no cleanup steps registered"
                : counts.entrySet().stream()
                        .map(e -> e.getKey() + "=" + (e.getValue() < 0 ? "failed" : e.getValue()))
                        .collect(Collectors.joining(", "));
        log.info("Expired data purge: {}", summary);
        return counts;
    }
}
