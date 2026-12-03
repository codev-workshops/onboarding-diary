package com.onboardingdiary.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.onboardingdiary.domain.User;
import com.onboardingdiary.domain.UserRole;
import io.jsonwebtoken.JwtException;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class JwtServiceTest {

    private static final String SECRET = "unit-test-onboarding-diary-jwt-secret-key-min-256-bits!!";

    @Test
    void rejectsShortSecret() {
        assertThatThrownBy(() -> new JwtService("too-short", 60_000, Clock.systemUTC()))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void generatesAndParsesTokenWithMillisecondPrecision() {
        JwtService jwtService = new JwtService(SECRET, 60_000, Clock.systemUTC());
        User user = new User();
        user.setId(UUID.randomUUID());
        user.setRole(UserRole.RECRUIT);

        Instant issuedAt = Instant.ofEpochMilli(System.currentTimeMillis());
        String token = jwtService.generateToken(user, issuedAt);

        JwtService.ParsedToken parsed = jwtService.parseToken(token);
        assertThat(parsed.userId()).isEqualTo(user.getId());
        assertThat(parsed.issuedAtMs()).isEqualTo(issuedAt.toEpochMilli());
    }

    @Test
    void rejectsTamperedOrExpiredToken() {
        JwtService jwtService = new JwtService(SECRET, 60_000, Clock.systemUTC());
        User user = new User();
        user.setId(UUID.randomUUID());
        user.setRole(UserRole.PENDING);

        String valid = jwtService.generateToken(user, Instant.now());
        String tampered = valid.substring(0, valid.length() - 2) + "xx";
        assertThatThrownBy(() -> jwtService.parseToken(tampered))
                .isInstanceOf(JwtException.class);

        JwtService expiredJwtService = new JwtService(SECRET, -1_000, Clock.systemUTC());
        String expired = expiredJwtService.generateToken(user, Instant.now().minusSeconds(10));
        assertThatThrownBy(() -> jwtService.parseToken(expired))
                .isInstanceOf(JwtException.class);
    }
}
