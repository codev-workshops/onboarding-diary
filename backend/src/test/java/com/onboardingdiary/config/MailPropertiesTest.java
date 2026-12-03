package com.onboardingdiary.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mail.javamail.JavaMailSenderImpl;

class MailPropertiesTest {

    @Test
    void unconfiguredByDefaultAndValid() {
        MailProperties p = new MailProperties();
        assertThat(p.isConfigured()).isFalse();
        assertThat(p.getSecurity()).isEqualTo(MailProperties.Security.STARTTLS);
        assertThat(p.getFromName()).isEqualTo("Onboarding Diary");
        assertThat(p.getHealthCheckInterval()).isEqualTo(Duration.ofMinutes(15));
        assertThatCode(p::validate).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @CsvSource({"SSL,465", "STARTTLS,587", "NONE,25"})
    void portDefaultsBySecurityMode(MailProperties.Security security, int port) {
        MailProperties p = configured();
        p.setSecurity(security);
        assertThat(p.effectivePort()).isEqualTo(port);
        p.setPort(2525);
        assertThat(p.effectivePort()).isEqualTo(2525);
    }

    @ParameterizedTest
    @ValueSource(strings = {"username", "password", "fromAddress", "publicBaseUrl"})
    void configuredSmtpRequiresEachSetting(String field) {
        MailProperties p = configured();
        switch (field) {
            case "username" -> p.setUsername(" ");
            case "password" -> p.setPassword("");
            case "fromAddress" -> p.setFromAddress("");
            default -> p.setPublicBaseUrl("");
        }
        assertThatThrownBy(p::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("required when SMTP is configured");
    }

    @ParameterizedTest
    @ValueSource(strings = {"localhost:5173", "/relative", "ftp://host/path", "http://", "not a url"})
    void publicBaseUrlMustBeAbsoluteHttp(String url) {
        MailProperties p = configured();
        p.setPublicBaseUrl(url);
        assertThatThrownBy(p::validate).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("APP_PUBLIC_BASE_URL");
    }

    @Test
    void rejectsInvalidFromAddressPortAndInterval() {
        MailProperties badFrom = configured();
        badFrom.setFromAddress("not-an-email");
        assertThatThrownBy(badFrom::validate).hasMessageContaining("APP_MAIL_FROM_ADDRESS");

        MailProperties badPort = configured();
        badPort.setPort(70000);
        assertThatThrownBy(badPort::validate).hasMessageContaining("APP_MAIL_PORT");

        MailProperties badInterval = new MailProperties();
        badInterval.setHealthCheckInterval(Duration.ofSeconds(30));
        assertThatThrownBy(badInterval::validate).hasMessageContaining("PT1M");
    }

    @Test
    void validationMessagesNeverContainThePassword() {
        MailProperties p = configured();
        p.setPassword("super-secret-value");
        p.setFromAddress("bad");
        assertThatThrownBy(p::validate).message().doesNotContain("super-secret-value");
    }

    @Test
    void trimsTrailingSlashFromBaseUrl() {
        MailProperties p = configured();
        p.setPublicBaseUrl(" https://diary.example.com/ ");
        assertThat(p.trimmedPublicBaseUrl()).isEqualTo("https://diary.example.com");
        assertThatCode(p::validate).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @CsvSource({"SSL,mail.smtp.ssl.enable", "STARTTLS,mail.smtp.starttls.required"})
    void senderAppliesSecurityModeAndThirtySecondTimeouts(MailProperties.Security security, String flag) {
        MailProperties p = configured();
        p.setSecurity(security);
        JavaMailSenderImpl sender = MailConfig.buildSender(p);
        assertThat(sender.getHost()).isEqualTo("smtp.example.com");
        assertThat(sender.getPort()).isEqualTo(p.effectivePort());
        assertThat(sender.getJavaMailProperties().getProperty(flag)).isEqualTo("true");
        assertThat(sender.getJavaMailProperties().getProperty("mail.smtp.connectiontimeout")).isEqualTo("30000");
        assertThat(sender.getJavaMailProperties().getProperty("mail.smtp.timeout")).isEqualTo("30000");
        assertThat(sender.getJavaMailProperties().getProperty("mail.smtp.writetimeout")).isEqualTo("30000");
    }

    @Test
    void plainModeSetsNoTlsFlags() {
        MailProperties p = configured();
        p.setSecurity(MailProperties.Security.NONE);
        JavaMailSenderImpl sender = MailConfig.buildSender(p);
        assertThat(sender.getJavaMailProperties()).doesNotContainKeys("mail.smtp.ssl.enable", "mail.smtp.starttls.enable");
    }

    private static MailProperties configured() {
        MailProperties p = new MailProperties();
        p.setHost("smtp.example.com");
        p.setUsername("mailer");
        p.setPassword("secret");
        p.setFromAddress("noreply@example.com");
        p.setPublicBaseUrl("http://localhost:5173");
        return p;
    }
}
