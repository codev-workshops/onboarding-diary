package com.onboardingdiary.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record SearchResponse(
        String query,
        String type,
        List<String> tags,
        String tagMatch,
        SearchCounts counts,
        SearchGroup tasks,
        SearchGroup issues,
        SearchGroup feedback,
        SearchGroup notes
) {

    public record SearchCounts(
            long tasks,
            long issues,
            long feedback,
            long notes,
            long total
    ) {
        public static SearchCounts of(long tasks, long issues, long feedback, long notes) {
            return new SearchCounts(tasks, issues, feedback, notes, tasks + issues + feedback + notes);
        }
    }

    public record SearchGroup(
            List<SearchHit> items,
            long totalElements,
            int totalPages,
            int page,
            int size
    ) {
        public static SearchGroup empty(long totalElements, int page, int size) {
            int totalPages = size > 0 ? (int) Math.ceil((double) totalElements / size) : 0;
            return new SearchGroup(List.of(), totalElements, totalPages, page, size);
        }
    }

    public record SearchHit(
            UUID id,
            String type,
            String title,
            String status,
            LocalDate entryDate,
            UUID recruitId,
            String recruitName,
            List<String> tags
    ) {
    }
}
