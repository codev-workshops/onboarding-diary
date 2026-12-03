package com.onboardingdiary.export;

import java.util.List;
import java.util.stream.Collectors;

public final class CsvWriterUtil {

    private CsvWriterUtil() {
    }

    public static String toRow(List<String> cells) {
        return cells.stream()
                .map(CsvWriterUtil::escapeCell)
                .collect(Collectors.joining(",")) + "\r\n";
    }

    public static String escapeCell(String raw) {
        if (raw == null) {
            return "";
        }
        String sanitized = neutralizeFormula(raw);
        boolean needsQuotes = sanitized.contains(",")
                || sanitized.contains("\"")
                || sanitized.contains("\n")
                || sanitized.contains("\r");
        if (!needsQuotes) {
            return sanitized;
        }
        return "\"" + sanitized.replace("\"", "\"\"") + "\"";
    }

    private static String neutralizeFormula(String value) {
        if (value.isEmpty()) {
            return value;
        }
        char first = value.charAt(0);
        if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
            return "'" + value;
        }
        return value;
    }
}
