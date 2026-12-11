package com.codev.diary.auth;

/** Shared password rule (G11); the UI enforces the same rule with Zod. */
public final class PasswordPolicy {

    public static final String REGEX = "^(?=.*[A-Za-z])(?=.*\\d).{10,100}$";
    public static final String MESSAGE = "must be 10-100 characters and contain at least one letter and one digit";

    private PasswordPolicy() {}
}
