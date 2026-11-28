package com.codev.onboardingdiary.common;

import java.util.Map;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/** Builds a validated {@link Pageable}; sort properties are whitelisted per resource. */
public final class Paging {

    public static final int MAX_SIZE = 100;

    private Paging() {
    }

    /**
     * @param allowed maps public sort keys (e.g. {@code taskDate}) to entity properties
     */
    public static Pageable of(Integer page, Integer size, String sort, Map<String, String> allowed, Sort defaultSort) {
        int p = page == null ? 0 : page;
        int s = size == null ? 20 : size;
        FieldErrors errors = new FieldErrors();
        errors.check(p >= 0, "page", "must be greater than or equal to 0");
        errors.check(s >= 1 && s <= MAX_SIZE, "size", "must be between 1 and " + MAX_SIZE);
        errors.throwIfAny();
        Sort resolved = defaultSort;
        if (sort != null && !sort.isBlank()) {
            String[] parts = sort.split(",");
            String property = allowed.get(parts[0].trim());
            if (property == null || parts.length > 2) {
                throw ApiException.invalidField("sort", "must be one of " + allowed.keySet() + " optionally followed by ,asc or ,desc");
            }
            Sort.Direction direction = Sort.Direction.ASC;
            if (parts.length == 2) {
                direction = Sort.Direction.fromOptionalString(parts[1].trim())
                        .orElseThrow(() -> ApiException.invalidField("sort", "direction must be asc or desc"));
            }
            resolved = Sort.by(direction, property).and(defaultSort);
        }
        return PageRequest.of(p, s, resolved);
    }
}
