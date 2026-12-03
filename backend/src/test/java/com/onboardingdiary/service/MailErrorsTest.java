package com.onboardingdiary.service;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.mail.AuthenticationFailedException;
import jakarta.mail.MessagingException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSenderImpl;

class MailErrorsTest {

    private static final String PASSWORD = "S3cr3t-Pa55";
    private static final String USERNAME = "relay-user@company.com";

    @Test
    void authenticationFailureDropsServerTextThatMayEchoCredentials() {
        Exception ex = new MailSendException("send failed",
                new AuthenticationFailedException("535 bad credentials for " + USERNAME + " / " + PASSWORD));
        String reason = MailErrors.reason(ex, PASSWORD, USERNAME);
        assertThat(reason).isEqualTo(MailErrors.AUTH_FAILED).doesNotContain(PASSWORD).doesNotContain(USERNAME);
    }

    @Test
    void redactsPlainAndBase64SecretsInOtherFailures() {
        String b64 = Base64.getEncoder().encodeToString(PASSWORD.getBytes(StandardCharsets.UTF_8));
        Exception ex = new MessagingException("outer",
                new IllegalStateException("relay said: pass=" + PASSWORD + " auth=" + b64 + " user=" + USERNAME));
        String reason = MailErrors.reason(ex, PASSWORD, USERNAME);
        assertThat(reason)
                .startsWith("IllegalStateException: relay said:")
                .doesNotContain(PASSWORD)
                .doesNotContain(b64)
                .doesNotContain(USERNAME)
                .contains(MailErrors.REDACTED);
    }

    @Test
    void blankOrMissingSecretsAreIgnoredAndLongTextIsTruncated() {
        String reason = MailErrors.reason(new RuntimeException("x".repeat(500)), "", null);
        assertThat(reason).hasSize(300).endsWith("…");
        assertThat(MailErrors.reason(new RuntimeException())).isEqualTo("RuntimeException");
    }

    @Test
    void transportRedactsItsConfiguredCredentials() {
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost("smtp.company.com");
        sender.setUsername(USERNAME);
        sender.setPassword(PASSWORD);
        SmtpTransport transport = new SmtpTransport(sender);
        String reason = transport.describeFailure(
                new MessagingException("Could not connect as " + USERNAME + " with " + PASSWORD));
        assertThat(reason).doesNotContain(PASSWORD).doesNotContain(USERNAME);
        assertThat(new SmtpTransport(null).describeFailure(new RuntimeException("boom")))
                .isEqualTo("RuntimeException: boom");
    }
}
