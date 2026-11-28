package com.codev.onboardingdiary.note;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;

public record NoteRequest(
        @NotBlank @Size(max = 150) String title,
        @NotBlank @Size(max = 10000) String content,
        @NotNull LocalDate noteDate,
        Boolean pinned,
        List<String> tags,
        Integer version) {
}
