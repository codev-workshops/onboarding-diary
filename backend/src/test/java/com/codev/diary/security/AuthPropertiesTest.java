package com.codev.diary.security;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class AuthPropertiesTest {

    private static final String SECRET = "x".repeat(AuthProperties.MIN_SECRET_BYTES);

    @Test
    void rejectsShortOrMissingSecret() {
        assertThatThrownBy(() -> new AuthProperties("short", 60, 7, 30, "http://x"))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new AuthProperties(null, 60, 7, 30, "http://x"))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void rejectsNonPositiveTtls() {
        assertThatThrownBy(() -> new AuthProperties(SECRET, 0, 7, 30, "http://x"))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new AuthProperties(SECRET, 60, 0, 30, "http://x"))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new AuthProperties(SECRET, 60, 7, 0, "http://x"))
                .isInstanceOf(IllegalStateException.class);
    }
}
