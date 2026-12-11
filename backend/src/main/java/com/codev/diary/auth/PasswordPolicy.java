package com.codev.diary.auth;

import com.codev.diary.common.InvalidRequestException;
import java.nio.charset.StandardCharsets;

/** Shared password rule (G11); the UI enforces the same rule with Zod. */
public final class PasswordPolicy {

    /** BCrypt only uses (and Spring Security rejects anything beyond) the first 72 bytes. */
    public static final int MAX_BYTES = 72;

    public static final String REGEX = "^(?=.*[A-Za-z])(?=.*\\d).{10,72}$";
    public static final String MESSAGE = "must be 10-72 characters and contain at least one letter and one digit";

    private PasswordPolicy() {}

    /** Rejects passwords that fit the character limit but exceed BCrypt's byte limit (multi-byte characters). */
    static void requireEncodable(String field, String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            throw InvalidRequestException.forField(field, "must be at most " + MAX_BYTES + " bytes");
        }
    }
}
