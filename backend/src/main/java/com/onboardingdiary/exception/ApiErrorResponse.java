package com.onboardingdiary.exception;

import java.time.Instant;
import java.util.List;

public record ApiErrorResponse(ErrorBody error) {

    public record ErrorBody(
            String code,
            String message,
            List<ApiException.FieldErrorDetail> details,
            Instant timestamp,
            String path
    ) {
    }

    public static ApiErrorResponse of(
            String code,
            String message,
            List<ApiException.FieldErrorDetail> details,
            String path
    ) {
        return new ApiErrorResponse(new ErrorBody(
                code,
                message,
                details == null ? List.of() : details,
                Instant.now(),
                path
        ));
    }
}
