package com.onboardingdiary.dto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.onboardingdiary.exception.BadRequestException;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

class PaginationUtilsTest {

    private static final Set<String> ALLOWED = Set.of("entryDate", "createdAt", "title");
    private static final Sort DEFAULT_SORT = Sort.by(Sort.Direction.DESC, "entryDate");

    @Test
    void usesDefaultsWhenPageableIsNull() {
        Pageable result = PaginationUtils.sanitize(null, ALLOWED, DEFAULT_SORT);
        assertThat(result.getPageNumber()).isEqualTo(0);
        assertThat(result.getPageSize()).isEqualTo(20);
        assertThat(result.getSort()).isEqualTo(DEFAULT_SORT);
    }

    @Test
    void capsSizeAtMax100() {
        Pageable requested = PageRequest.of(1, 500, Sort.by(Sort.Direction.ASC, "title"));
        Pageable result = PaginationUtils.sanitize(requested, ALLOWED, DEFAULT_SORT);
        assertThat(result.getPageNumber()).isEqualTo(1);
        assertThat(result.getPageSize()).isEqualTo(100);
        assertThat(result.getSort()).isEqualTo(Sort.by(Sort.Direction.ASC, "title"));
    }

    @Test
    void rejectsNonWhitelistedSortField() {
        Pageable requested = PageRequest.of(0, 20, Sort.by("passwordHash"));
        assertThatThrownBy(() -> PaginationUtils.sanitize(requested, ALLOWED, DEFAULT_SORT))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("passwordHash");
    }
}
