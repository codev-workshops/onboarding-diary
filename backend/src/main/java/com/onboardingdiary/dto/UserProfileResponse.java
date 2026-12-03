package com.onboardingdiary.dto;

import com.onboardingdiary.domain.AccountStatus;
import com.onboardingdiary.domain.UserRole;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record UserProfileResponse(
        UUID id,
        String email,
        String name,
        UserRole role,
        AccountStatus accountStatus,
        UUID departmentId,
        String departmentName,
        UUID managerId,
        String managerName,
        LocalDate startDate,
        Long version,
        TwoFactorStatusResponse twoFactor,
        Instant emailVerificationExpiresAt
) {
}
