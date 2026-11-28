package com.codev.onboardingdiary.search;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public final class SearchDtos {

    private SearchDtos() {
    }

    public enum EntryType { TASK, ISSUE, FEEDBACK, NOTE }

    public record SearchResult(EntryType type, Long id, Long recruitId, String recruitName, String title,
                               String snippet, LocalDate date, String status, List<String> tags) {
    }

    public record SearchResponse(List<SearchResult> results, long total, Map<EntryType, Long> countsByType,
                                 int page, int size, int totalPages) {
    }

    public record TagCount(String tag, long count) {
    }
}
