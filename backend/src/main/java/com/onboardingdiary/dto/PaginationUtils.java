package com.onboardingdiary.dto;

import com.onboardingdiary.exception.BadRequestException;
import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

public final class PaginationUtils {

    public static final int DEFAULT_PAGE = 0;
    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = 100;

    private PaginationUtils() {
    }

    public static Pageable sanitize(
            Pageable pageable,
            Set<String> allowedSortFields,
            Sort defaultSort
    ) {
        int page = pageable == null ? DEFAULT_PAGE : Math.max(0, pageable.getPageNumber());
        int rawSize = pageable == null ? DEFAULT_SIZE : pageable.getPageSize();
        int size = rawSize <= 0 ? DEFAULT_SIZE : Math.min(rawSize, MAX_SIZE);

        Sort sort = (pageable == null || pageable.getSort().isUnsorted())
                ? defaultSort
                : validateSort(pageable.getSort(), allowedSortFields);

        return PageRequest.of(page, size, sort);
    }

    private static Sort validateSort(Sort requested, Set<String> allowedSortFields) {
        for (Sort.Order order : requested) {
            if (!allowedSortFields.contains(order.getProperty())) {
                throw new BadRequestException(
                        "INVALID_SORT_FIELD",
                        "Unsupported sort field: " + order.getProperty()
                );
            }
        }
        return requested;
    }
}
