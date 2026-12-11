package com.codev.diary.common;

/** Maps to 409 when a status change is not allowed from the current state. */
public class InvalidTransitionException extends ConflictException {

    public InvalidTransitionException(String message) {
        super(message);
    }

    public static InvalidTransitionException of(Object from, Object to) {
        return new InvalidTransitionException("Cannot change status from " + from + " to " + to + ".");
    }
}
