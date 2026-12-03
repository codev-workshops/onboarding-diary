package com.onboardingdiary.service;

import jakarta.mail.AuthenticationFailedException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/** Secret-free, short descriptions of mail failures for notifications and logs. */
final class MailErrors {

    static final String REDACTED = "[redacted]";
    static final String AUTH_FAILED = "AuthenticationFailedException: SMTP server rejected the configured credentials";
    private static final int MAX_REASON = 300;

    private MailErrors() {
    }

    /**
     * Root-cause class and message. Server text of authentication failures is dropped (relays may echo
     * the credentials), and every given secret, plain or Base64 as sent by AUTH LOGIN/PLAIN, is redacted.
     */
    static String reason(Throwable error, String... secrets) {
        Throwable root = error;
        for (Throwable t = error; t != null; t = t.getCause() == t ? null : t.getCause()) {
            if (t instanceof AuthenticationFailedException) {
                return AUTH_FAILED;
            }
            root = t;
        }
        String message = root.getMessage();
        String text = root.getClass().getSimpleName()
                + (message == null || message.isBlank() ? "" : ": " + message.strip().replaceAll("\\s+", " "));
        text = redact(text, secrets);
        return text.length() <= MAX_REASON ? text : text.substring(0, MAX_REASON - 1) + "…";
    }

    static String redact(String text, String... secrets) {
        if (secrets == null) {
            return text;
        }
        String result = text;
        for (String secret : secrets) {
            if (secret == null || secret.isBlank()) {
                continue;
            }
            result = result.replace(secret, REDACTED);
            String encoded = Base64.getEncoder().encodeToString(secret.getBytes(StandardCharsets.UTF_8));
            result = result.replace(encoded, REDACTED);
        }
        return result;
    }
}
