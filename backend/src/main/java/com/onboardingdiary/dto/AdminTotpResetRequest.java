package com.onboardingdiary.dto;

import jakarta.validation.constraints.Size;

/** Acting Admin's re-authentication: own TOTP/recovery code when enrolled, otherwise own password. */
public record AdminTotpResetRequest(
        @Size(max = 20) String code,
        @Size(max = 20) String recoveryCode,
        @Size(max = 200) String password
) {
}
