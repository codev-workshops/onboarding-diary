package com.codev.diary.common;

/** Maps to 401, e.g. bad login credentials or an invalid refresh token. */
public class UnauthorizedException extends RuntimeException {

    public UnauthorizedException(String message) {
        super(message);
    }
}
