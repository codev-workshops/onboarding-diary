package com.onboardingdiary.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;

public record CreateAdditionalNoteRequest(
        @NotNull(message = "Entry date is required.")
        LocalDate entryDate,

        @NotBlank(message = "Note title is required.")
        @Size(max = 150, message = "Note title must be at most 150 characters.")
        String title,

        @NotBlank(message = "Note content is required.")
        @Size(max = 10000, message = "Note content must be at most 10000 characters.")
        String content,

        List<String> tags
) {
}
