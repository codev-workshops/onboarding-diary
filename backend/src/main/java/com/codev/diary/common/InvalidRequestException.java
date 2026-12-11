package com.codev.diary.common;

import java.util.List;

/** Maps to 400 for business-rule violations that bean validation cannot express. */
public class InvalidRequestException extends RuntimeException {

    private final transient List<FieldErrorDto> errors;

    public InvalidRequestException(String message) {
        this(message, List.of());
    }

    public InvalidRequestException(String message, List<FieldErrorDto> errors) {
        super(message);
        this.errors = List.copyOf(errors);
    }

    public static InvalidRequestException forField(String field, String message) {
        return new InvalidRequestException(message, List.of(new FieldErrorDto(field, message)));
    }

    public List<FieldErrorDto> getErrors() {
        return errors;
    }
}
