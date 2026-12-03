package com.onboardingdiary.dto;

import com.onboardingdiary.domain.TotpPolicy;
import java.time.Instant;

public record TwoFactorStatusResponse(
        TotpPolicy policy,
        boolean enrolled,
        Instant enrolledAt,
        long recoveryCodesRemaining
) {
}
