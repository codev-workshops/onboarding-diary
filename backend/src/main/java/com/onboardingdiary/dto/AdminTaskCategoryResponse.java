package com.onboardingdiary.dto;

import java.time.Instant;
import java.util.UUID;

public record AdminTaskCategoryResponse(
        UUID id,
        String code,
        String name,
        UUID departmentId,
        String departmentName,
        boolean departmentActive,
        boolean active,
        long taskCount,
        Long version,
        Instant updatedAt
) {
}
