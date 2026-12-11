package com.codev.diary.notes;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record UpdateNoteRequest(
        LocalDate entryDate,
        @NotBlank @Size(max = 200) String title,
        @NotBlank @Size(max = 20000) String body,
        Boolean isPrivate) {}
