package com.onboardingdiary.service;

/**
 * A rendered email. {@code purpose} names the message in failure notifications, e.g. "Verification email".
 * {@code htmlBody} is optional and must already be HTML-escaped by the caller.
 */
public record OutgoingMail(String to, String subject, String textBody, String htmlBody, String purpose) {
}
