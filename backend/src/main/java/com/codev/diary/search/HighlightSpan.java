package com.codev.diary.search;

/** 0-based half-open character span {@code [start, end)} highlighting a match in plain text. */
public record HighlightSpan(int start, int end) {}
