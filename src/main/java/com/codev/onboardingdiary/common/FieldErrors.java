package com.codev.onboardingdiary.common;

import java.util.ArrayList;
import java.util.List;
import org.springframework.http.HttpStatus;

/** Collects field-level validation errors and throws a single 400 when any exist. */
public class FieldErrors {

    private final List<FieldErrorDto> errors = new ArrayList<>();

    public FieldErrors add(String field, String message) {
        errors.add(new FieldErrorDto(field, message));
        return this;
    }

    public FieldErrors check(boolean condition, String field, String message) {
        if (!condition) {
            add(field, message);
        }
        return this;
    }

    public void throwIfAny() {
        if (!errors.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Validation failed", errors);
        }
    }
}
