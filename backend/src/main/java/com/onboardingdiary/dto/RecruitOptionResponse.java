package com.onboardingdiary.dto;

import java.util.UUID;

public record RecruitOptionResponse(
        UUID id,
        String name,
        String email,
        UUID departmentId,
        String departmentName
) {
}
