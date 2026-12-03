package com.onboardingdiary.dto;

import java.util.UUID;

public record ReferenceItemResponse(
        UUID id,
        String code,
        String name,
        boolean active,
        UUID departmentId
) {
}
