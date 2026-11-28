package com.codev.onboardingdiary.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.codev.onboardingdiary.common.ApiException;
import com.codev.onboardingdiary.search.SearchDtos.EntryType;
import java.util.EnumSet;
import java.util.List;
import org.junit.jupiter.api.Test;

class SearchServiceTest {

    @Test
    void snippetCentresOnMatch() {
        String body = "a".repeat(300) + " needle " + "b".repeat(300);
        String s = SearchService.snippet(body, "NEEDLE");
        assertThat(s).startsWith("…").endsWith("…").contains("needle");
        assertThat(s.length()).isLessThanOrEqualTo(SearchService.SNIPPET_LENGTH + 2);
        assertThat(SearchService.snippet("short\n\ntext", null)).isEqualTo("short text");
        assertThat(SearchService.snippet(body, null)).startsWith("aaa").endsWith("…");
        assertThat(SearchService.snippet("  ", "x")).isNull();
    }

    @Test
    void parsesFilters() {
        assertThat(SearchService.parseTypes(null)).isEqualTo(EnumSet.allOf(EntryType.class));
        assertThat(SearchService.parseTypes(List.of("task,Note", "TASK"))).containsExactly(EntryType.TASK, EntryType.NOTE);
        assertThatThrownBy(() -> SearchService.parseTypes(List.of("x"))).isInstanceOf(ApiException.class);
        assertThat(SearchService.parseTags(List.of("Java, java", "spring"))).containsExactly("java", "spring");
        assertThat(SearchService.parseMatch(null)).isTrue();
        assertThat(SearchService.parseMatch("ANY")).isFalse();
    }
}
