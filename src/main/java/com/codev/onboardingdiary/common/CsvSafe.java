package com.codev.onboardingdiary.common;

/** Neutralises spreadsheet formula injection in exported CSV cells. */
public final class CsvSafe {

    private CsvSafe() {
    }

    public static String cell(String value) {
        if (value == null || value.isEmpty()) {
            return value == null ? "" : value;
        }
        char first = value.charAt(0);
        if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
            return "'" + value;
        }
        return value;
    }
}
