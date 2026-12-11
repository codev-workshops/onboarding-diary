package com.codev.diary.search;

import java.time.Instant;
import java.util.List;

public record SearchHitDto(
        Long id,
        SearchEntityType type,
        String title,
        String snippet,
        List<HighlightSpan> titleHighlights,
        List<HighlightSpan> snippetHighlights,
        Instant timestamp,
        String targetUrl,
        String subtitle) {}
