package com.onboardingdiary.dto;

import java.time.Instant;
import java.util.UUID;

public record AdminDepartmentResponse(
        UUID id,
        String code,
        String name,
        boolean active,
        long userCount,
        boolean inUse,
        Long version,
        Instant updatedAt
) {
}
