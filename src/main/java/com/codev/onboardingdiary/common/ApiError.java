package com.codev.onboardingdiary.common;

import java.time.Instant;
import java.util.List;

public record ApiError(Instant timestamp, int status, String error, String message, String path,
                       String requestId, List<FieldErrorDto> fieldErrors) {
}
