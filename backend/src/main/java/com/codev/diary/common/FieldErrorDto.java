package com.codev.diary.common;

/** One entry of the {@code errors} array in a 400 problem response. */
public record FieldErrorDto(String field, String message) {}
