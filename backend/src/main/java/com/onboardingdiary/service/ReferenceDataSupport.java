package com.onboardingdiary.service;

import com.onboardingdiary.exception.ConflictException;
import java.util.Locale;
import org.springframework.dao.DataIntegrityViolationException;

final class ReferenceDataSupport {

    private ReferenceDataSupport() {
    }

    static String likePattern(String query) {
        if (query == null || query.isBlank()) {
            return null;
        }
        String escaped = query.trim().toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
        return "%" + escaped + "%";
    }

    static void requireVersion(Long current, Long requested) {
        if (requested == null || !requested.equals(current)) {
            throw new ConflictException("OPTIMISTIC_LOCK_CONFLICT",
                    "This item was modified by another session. Please reload and try again.");
        }
    }

    static boolean violates(DataIntegrityViolationException e, String constraintName) {
        Throwable cause = e.getMostSpecificCause();
        String message = cause == null ? e.getMessage() : cause.getMessage();
        return message != null && message.toLowerCase(Locale.ROOT).contains(constraintName);
    }

    static ConflictException inUse(String message) {
        return new ConflictException("REFERENCE_DATA_IN_USE", message);
    }
}
