package com.onboardingdiary.service;

import com.onboardingdiary.exception.BadRequestException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Shared tag normalization and validation for Tasks, Issues and Additional Notes (ADR-34, US-71). */
public final class TagNormalizer {

    public static final int MAX_TAGS = 20;
    public static final int MAX_TAG_LENGTH = 30;

    private TagNormalizer() {
    }

    public static Set<String> normalize(List<String> rawTags) {
        Set<String> normalized = new LinkedHashSet<>();
        if (rawTags == null) {
            return normalized;
        }
        for (String raw : rawTags) {
            if (raw == null) {
                continue;
            }
            String trimmed = raw.trim().toLowerCase(Locale.ROOT);
            if (trimmed.isEmpty()) {
                continue;
            }
            if (trimmed.length() > MAX_TAG_LENGTH) {
                throw new BadRequestException(
                        "INVALID_TAG",
                        "Each tag must be at most " + MAX_TAG_LENGTH + " characters."
                );
            }
            normalized.add(trimmed);
            if (normalized.size() > MAX_TAGS) {
                throw new BadRequestException(
                        "TOO_MANY_TAGS",
                        "A record can have at most " + MAX_TAGS + " unique tags."
                );
            }
        }
        return normalized;
    }

    /**
     * Parses query-parameter tag lists accepting both repeated params ({@code ?tags=a&tags=b})
     * and comma-separated values ({@code ?tags=a,b}).
     */
    public static List<String> normalizeFilter(List<String> rawTags, String singleAlias) {
        Set<String> result = new LinkedHashSet<>();
        if (rawTags != null) {
            for (String entry : rawTags) {
                if (entry == null) {
                    continue;
                }
                for (String part : entry.split(",")) {
                    String trimmed = part.trim().toLowerCase(Locale.ROOT);
                    if (!trimmed.isEmpty()) {
                        result.add(trimmed);
                    }
                }
            }
        }
        if (result.isEmpty() && singleAlias != null && !singleAlias.isBlank()) {
            result.add(singleAlias.trim().toLowerCase(Locale.ROOT));
        }
        return new ArrayList<>(result);
    }

    public static List<String> normalizeFilter(List<String> rawTags) {
        return normalizeFilter(rawTags, null);
    }

    public static String escapeLike(String raw) {
        return raw.replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }
}
