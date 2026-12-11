package com.codev.diary.common;

import java.util.List;
import java.util.function.Function;
import org.springframework.data.domain.Page;

/** Standard list response: {@code items} plus 0-based {@code page}, {@code size} and {@code totalElements}. */
public record PageResponse<T>(List<T> items, int page, int size, long totalElements) {

    /** Upper bound for {@code size}; also enforced for {@code Pageable} parameters via spring.data.web config. */
    public static final int MAX_PAGE_SIZE = 100;

    public PageResponse {
        items = List.copyOf(items);
    }

    public static <T> PageResponse<T> from(Page<T> page) {
        return new PageResponse<>(page.getContent(), page.getNumber(), page.getSize(), page.getTotalElements());
    }

    public static <E, T> PageResponse<T> from(Page<E> page, Function<? super E, ? extends T> mapper) {
        return from(page.map(mapper));
    }
}
