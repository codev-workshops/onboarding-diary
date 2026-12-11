package com.codev.diary.search;

import java.time.LocalDate;
import java.util.List;

public record SearchResponse(
        String query, LocalDate from, LocalDate to, long totalMatches, List<SearchGroupDto> groups) {}
