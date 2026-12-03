package com.onboardingdiary.exception;

import java.util.List;
import org.springframework.http.HttpStatus;

public class ConflictException extends ApiException {

    public ConflictException(String code, String message) {
        super(HttpStatus.CONFLICT, code, message);
    }

    public ConflictException(String code, String message, List<FieldErrorDetail> details) {
        super(HttpStatus.CONFLICT, code, message, details);
    }
}
