package com.onboardingdiary.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import com.onboardingdiary.config.BusinessTime;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

class ExpiredDataPurgeJobTest {

    private static final Instant NOW = Instant.parse("2026-06-01T10:00:00Z");
    private final BusinessTime time = new BusinessTime(Clock.fixed(NOW, ZoneOffset.UTC), ZoneOffset.UTC);

    @Test
    void runsEveryStepInItsOwnTransactionWithInjectedNow() {
        CountingTxManager tx = new CountingTxManager();
        List<Instant> seen = new ArrayList<>();
        PurgeStep a = step("emailVerifications", now -> { seen.add(now); return 2; });
        PurgeStep b = step("mfaChallenges", now -> { seen.add(now); return 0; });

        ExpiredDataPurgeJob job = new ExpiredDataPurgeJob(List.of(a, b), time, tx, Duration.ofMinutes(15));

        assertThat(job.run()).containsExactly(
                java.util.Map.entry("emailVerifications", 2), java.util.Map.entry("mfaChallenges", 0));
        assertThat(seen).containsExactly(NOW, NOW);
        assertThat(tx.commits).isEqualTo(2);
    }

    @Test
    void failingStepIsRolledBackAndDoesNotStopOthers() {
        CountingTxManager tx = new CountingTxManager();
        PurgeStep bad = step("resetTokens", now -> { throw new IllegalStateException("db down"); });
        PurgeStep good = step("totpSetups", now -> 1);
        ExpiredDataPurgeJob job = new ExpiredDataPurgeJob(List.of(bad, good), time, tx, Duration.ofMinutes(15));

        assertThatCode(job::scheduledRun).doesNotThrowAnyException();
        assertThat(job.run()).containsEntry("resetTokens", -1).containsEntry("totpSetups", 1);
        assertThat(tx.rollbacks).isEqualTo(2);
    }

    @Test
    void noStepsIsANoOp() {
        ExpiredDataPurgeJob job = new ExpiredDataPurgeJob(List.of(), time, mock(PlatformTransactionManager.class),
                Duration.ofMinutes(15));
        assertThat(job.run()).isEmpty();
    }

    @Test
    void intervalBelowOneMinuteFailsStartup() {
        ExpiredDataPurgeJob job = new ExpiredDataPurgeJob(List.of(), time, mock(PlatformTransactionManager.class),
                Duration.ofSeconds(59));
        assertThatThrownBy(job::validateInterval).hasMessageContaining("APP_CLEANUP_INTERVAL");
        assertThatCode(new ExpiredDataPurgeJob(List.of(), time, mock(PlatformTransactionManager.class),
                Duration.ofMinutes(1))::validateInterval).doesNotThrowAnyException();
    }

    private static PurgeStep step(String name, java.util.function.Function<Instant, Integer> body) {
        return new PurgeStep() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public int purge(Instant now) {
                return body.apply(now);
            }
        };
    }

    private static final class CountingTxManager extends AbstractPlatformTransactionManager {
        int commits;
        int rollbacks;

        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
            commits++;
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
            rollbacks++;
        }
    }
}
