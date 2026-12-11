package com.codev.diary.common;

/** Maps to 409, e.g. a duplicate unique value. */
public class ConflictException extends RuntimeException {

    public ConflictException(String message) {
        super(message);
    }
}
