package com.codev.diary.search;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Plain-text snippet extraction, highlight span computation, and SQL LIKE escaping. */
public final class SearchHighlighter {

    static final int DEFAULT_SNIPPET_LENGTH = 140;

    private SearchHighlighter() {}

    /** Escapes {@code \}, {@code %}, and {@code _} and wraps the lower-cased query in {@code %...%}. */
    public static String toLikePattern(String query) {
        String escaped = query.toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
        return "%" + escaped + "%";
    }

    /** Returns 0-based {@code [start, end)} spans for all non-overlapping case-insensitive matches. */
    public static List<HighlightSpan> findHighlights(String text, String query) {
        if (text == null || text.isEmpty() || query == null || query.isEmpty()) {
            return List.of();
        }
        int qLen = query.length();
        int limit = text.length() - qLen;
        if (limit < 0) {
            return List.of();
        }
        List<HighlightSpan> spans = new ArrayList<>();
        int i = 0;
        while (i <= limit) {
            if (text.regionMatches(true, i, query, 0, qLen)) {
                spans.add(new HighlightSpan(i, i + qLen));
                i += qLen;
            } else {
                i++;
            }
        }
        return List.copyOf(spans);
    }

    /** Extracts a ~140-char plain-text snippet centered around the first case-insensitive match. */
    public static String extractSnippet(String text, String query) {
        return extractSnippet(text, query, DEFAULT_SNIPPET_LENGTH);
    }

    static String extractSnippet(String text, String query, int maxLength) {
        if (text == null) {
            return "";
        }
        String normalized = text.replaceAll("\\s+", " ").trim();
        if (normalized.isEmpty() || normalized.length() <= maxLength) {
            return normalized;
        }
        int matchIdx = findFirstMatch(normalized, query);
        if (matchIdx < 0) {
            return normalized.substring(0, maxLength - 1).stripTrailing() + "…";
        }
        int qLen = query.length();
        if (qLen >= maxLength) {
            int end = Math.min(normalized.length(), matchIdx + maxLength);
            String prefix = matchIdx > 0 ? "…" : "";
            String suffix = end < normalized.length() ? "…" : "";
            return prefix + normalized.substring(matchIdx, end) + suffix;
        }
        int halfContext = (maxLength - qLen) / 2;
        int start = Math.max(0, matchIdx - halfContext);
        int end = Math.min(normalized.length(), start + maxLength);
        if (end - start < maxLength) {
            start = Math.max(0, end - maxLength);
        }
        String prefix = start > 0 ? "…" : "";
        String suffix = end < normalized.length() ? "…" : "";
        return prefix + normalized.substring(start, end) + suffix;
    }

    private static int findFirstMatch(String text, String query) {
        if (query == null || query.isEmpty()) {
            return -1;
        }
        int qLen = query.length();
        int limit = text.length() - qLen;
        for (int i = 0; i <= limit; i++) {
            if (text.regionMatches(true, i, query, 0, qLen)) {
                return i;
            }
        }
        return -1;
    }
}
