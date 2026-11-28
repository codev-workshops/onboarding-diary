package com.codev.onboardingdiary.common;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Tags are stored as a normalised, lower-case, comma-separated list. */
public final class TagUtils {

    public static final int MAX_TAGS = 10;
    public static final int MAX_TAG_LENGTH = 30;
    private static final Pattern TAG = Pattern.compile("^[a-z0-9][a-z0-9-]*$");

    private TagUtils() {
    }

    public static String normalize(List<String> tags) {
        if (tags == null || tags.isEmpty()) {
            return null;
        }
        Set<String> unique = new LinkedHashSet<>();
        for (String raw : tags) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            String tag = raw.trim().toLowerCase(Locale.ROOT);
            if (tag.length() > MAX_TAG_LENGTH || !TAG.matcher(tag).matches()) {
                throw ApiException.invalidField("tags",
                        "each tag must be 1-30 characters of lower-case letters, digits or '-' (invalid: '" + tag + "')");
            }
            unique.add(tag);
        }
        if (unique.size() > MAX_TAGS) {
            throw ApiException.invalidField("tags", "must contain at most " + MAX_TAGS + " tags");
        }
        return unique.isEmpty() ? null : String.join(",", unique);
    }

    public static List<String> toList(String stored) {
        if (stored == null || stored.isBlank()) {
            return List.of();
        }
        return Arrays.stream(stored.split(",")).filter(s -> !s.isBlank()).toList();
    }

    public static String normalizeFilter(String tag) {
        return tag == null || tag.isBlank() ? null : tag.trim().toLowerCase(Locale.ROOT);
    }
}
