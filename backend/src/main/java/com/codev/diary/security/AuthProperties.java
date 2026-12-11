package com.codev.diary.security;

import java.nio.charset.StandardCharsets;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Token settings bound from {@code app.auth.*} (env: JWT_SECRET, JWT_TTL_MINUTES, REFRESH_TOKEN_TTL_DAYS, ...). */
@ConfigurationProperties("app.auth")
public record AuthProperties(
        String jwtSecret,
        long jwtTtlMinutes,
        long refreshTokenTtlDays,
        long resetTokenTtlMinutes,
        String resetLinkBaseUrl) {

    static final int MIN_SECRET_BYTES = 32;

    public AuthProperties {
        if (jwtSecret == null || jwtSecret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_BYTES) {
            throw new IllegalStateException("JWT_SECRET must be at least " + MIN_SECRET_BYTES + " bytes for HS256.");
        }
        if (jwtTtlMinutes <= 0 || refreshTokenTtlDays <= 0 || resetTokenTtlMinutes <= 0) {
            throw new IllegalStateException("Token TTLs must be positive.");
        }
    }
}
