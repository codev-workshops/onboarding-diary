package com.codev.onboardingdiary.entry;

import com.codev.onboardingdiary.common.TagUtils;
import java.time.LocalDate;
import java.util.Locale;
import org.springframework.data.jpa.domain.Specification;

/** Reusable JPA specifications for filtering diary entries. */
public final class EntrySpecs {

    private EntrySpecs() {
    }

    public static <T> Specification<T> recruit(Long recruitId) {
        return (root, q, cb) -> cb.equal(root.get("recruit").get("id"), recruitId);
    }

    public static <T> Specification<T> dateBetween(String dateField, LocalDate from, LocalDate to) {
        return (root, q, cb) -> {
            if (from != null && to != null) {
                return cb.between(root.get(dateField), from, to);
            }
            if (from != null) {
                return cb.greaterThanOrEqualTo(root.get(dateField), from);
            }
            return to == null ? null : cb.lessThanOrEqualTo(root.get(dateField), to);
        };
    }

    public static <T> Specification<T> eq(String field, Object value) {
        return (root, q, cb) -> value == null ? null : cb.equal(root.get(field), value);
    }

    public static <T> Specification<T> tag(String tag) {
        String normalized = TagUtils.normalizeFilter(tag);
        return (root, q, cb) -> normalized == null ? null
                : cb.like(cb.concat(cb.concat(",", cb.coalesce(root.get("tags"), "")), ","),
                "%," + escape(normalized) + ",%", '\\');
    }

    public static <T> Specification<T> text(String q, String... fields) {
        if (q == null || q.isBlank()) {
            return (root, query, cb) -> null;
        }
        String pattern = "%" + escape(q.trim().toLowerCase(Locale.ROOT)) + "%";
        return (root, query, cb) -> cb.or(java.util.Arrays.stream(fields)
                .map(f -> cb.like(cb.lower(cb.coalesce(root.get(f), "")), pattern, '\\'))
                .toArray(jakarta.persistence.criteria.Predicate[]::new));
    }

    private static String escape(String s) {
        return s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
