package com.codev.diary.search;

import java.util.List;

public record SearchGroupDto(SearchEntityType type, long totalCount, List<SearchHitDto> items) {}
