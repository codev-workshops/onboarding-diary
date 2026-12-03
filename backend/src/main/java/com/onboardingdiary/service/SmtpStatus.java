package com.onboardingdiary.service;

import java.time.Instant;

public record SmtpStatus(State status, Instant lastCheckedAt, String message) {

    public enum State { UNKNOWN, OK, FAILED }

    public static SmtpStatus unknown() {
        return new SmtpStatus(State.UNKNOWN, null, null);
    }

    public boolean failed() {
        return status == State.FAILED;
    }
}
