package com.onboardingdiary.exception;

import org.springframework.http.HttpStatus;

/**
 * An error whose transaction must still commit, e.g. a wrong verification code whose failure counter
 * or session revocation has to persist. Services declare {@code noRollbackFor = CommittingApiException.class}.
 */
public class CommittingApiException extends ApiException {

    public CommittingApiException(HttpStatus status, String code, String message) {
        super(status, code, message);
    }
}
