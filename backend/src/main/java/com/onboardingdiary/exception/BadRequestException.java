package com.onboardingdiary.exception;

import java.util.List;
import org.springframework.http.HttpStatus;

public class BadRequestException extends ApiException {

    public BadRequestException(String code, String message) {
        super(HttpStatus.BAD_REQUEST, code, message);
    }

    public BadRequestException(String code, String message, List<FieldErrorDetail> details) {
        super(HttpStatus.BAD_REQUEST, code, message, details);
    }
}
