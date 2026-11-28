package com.codev.onboardingdiary.task;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;

public record TaskRequest(
        @NotBlank @Size(max = 150) String title,
        @Size(max = 4000) String description,
        @NotNull LocalDate taskDate,
        TaskStatus status,
        TaskPriority priority,
        @Min(0) @Max(1440) Integer timeSpentMinutes,
        List<String> tags,
        Integer version) {
}
