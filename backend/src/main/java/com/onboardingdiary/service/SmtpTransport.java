package com.onboardingdiary.service;

import jakarta.mail.MessagingException;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessagePreparator;

/** Thin holder for the SMTP sender; {@code null} sender means SMTP is not configured. */
public class SmtpTransport {

    private final JavaMailSenderImpl sender;

    public SmtpTransport(JavaMailSenderImpl sender) {
        this.sender = sender;
    }

    public boolean isConfigured() {
        return sender != null;
    }

    public String endpoint() {
        return sender == null ? "(not configured)" : sender.getHost() + ":" + sender.getPort();
    }

    /** Secret-free failure reason with the configured SMTP username and password redacted. */
    public String describeFailure(Throwable error) {
        return sender == null
                ? MailErrors.reason(error)
                : MailErrors.reason(error, sender.getPassword(), sender.getUsername());
    }

    public void send(MimeMessagePreparator preparator) {
        requireConfigured().send(preparator);
    }

    public void testConnection() throws MessagingException {
        requireConfigured().testConnection();
    }

    private JavaMailSenderImpl requireConfigured() {
        if (sender == null) {
            throw new IllegalStateException("SMTP is not configured (APP_MAIL_HOST is empty).");
        }
        return sender;
    }
}
