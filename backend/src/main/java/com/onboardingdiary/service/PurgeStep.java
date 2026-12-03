package com.onboardingdiary.service;

import java.time.Instant;

/**
 * One cleanup step of {@link ExpiredDataPurgeJob}. Each V2 feature that stores expiring rows (verification
 * accounts, login challenges, reset tokens, TOTP setups) contributes a step; each step runs in its own transaction.
 */
public interface PurgeStep {

    /** Short name used in the summary log line. */
    String name();

    /** Deletes or clears expired rows and returns how many rows were affected. Must be idempotent. */
    int purge(Instant now);
}
