package com.onboardingdiary.config;

import java.net.URI;
import java.time.Duration;
import lombok.Getter;
import lombok.Setter;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.util.StringUtils;

/**
 * Binding of {@code app.mail.*} and {@code app.public-base-url}. Setting {@code app.mail.host}
 * configures SMTP; the remaining required values are checked by {@link #validate()} at startup.
 */
@Getter
@Setter
public class MailProperties implements InitializingBean {

    public enum Security { NONE, SSL, STARTTLS }

    public static final Duration MIN_INTERVAL = Duration.ofMinutes(1);
    public static final Duration TIMEOUT = Duration.ofSeconds(30);

    private String host = "";
    private Integer port;
    private Security security = Security.STARTTLS;
    private String username = "";
    private String password = "";
    private String fromAddress = "";
    private String fromName = "Onboarding Diary";
    private Duration healthCheckInterval = Duration.ofMinutes(15);
    private String publicBaseUrl = "";

    public boolean isConfigured() {
        return StringUtils.hasText(host);
    }

    public int effectivePort() {
        if (port != null) {
            return port;
        }
        return switch (security) {
            case SSL -> 465;
            case STARTTLS -> 587;
            case NONE -> 25;
        };
    }

    public String trimmedPublicBaseUrl() {
        String url = publicBaseUrl == null ? "" : publicBaseUrl.trim();
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    @Override
    public void afterPropertiesSet() {
        validate();
    }

    public void validate() {
        if (healthCheckInterval == null || healthCheckInterval.compareTo(MIN_INTERVAL) < 0) {
            throw new IllegalStateException("app.mail.health-check-interval (APP_MAIL_HEALTH_CHECK_INTERVAL) must be at least PT1M.");
        }
        if (!isConfigured()) {
            return;
        }
        if (security == null) {
            throw new IllegalStateException("app.mail.security (APP_MAIL_SECURITY) must be NONE, SSL or STARTTLS.");
        }
        if (port != null && (port < 1 || port > 65535)) {
            throw new IllegalStateException("app.mail.port (APP_MAIL_PORT) must be between 1 and 65535.");
        }
        require(username, "app.mail.username (APP_MAIL_USERNAME)");
        require(password, "app.mail.password (APP_MAIL_PASSWORD)");
        require(fromAddress, "app.mail.from-address (APP_MAIL_FROM_ADDRESS)");
        if (!fromAddress.trim().matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
            throw new IllegalStateException("app.mail.from-address (APP_MAIL_FROM_ADDRESS) must be a valid email address.");
        }
        require(publicBaseUrl, "app.public-base-url (APP_PUBLIC_BASE_URL)");
        URI uri;
        try {
            uri = URI.create(trimmedPublicBaseUrl());
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException("app.public-base-url (APP_PUBLIC_BASE_URL) must be an absolute http(s) URL.");
        }
        if (!uri.isAbsolute() || uri.getHost() == null
                || !("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))) {
            throw new IllegalStateException("app.public-base-url (APP_PUBLIC_BASE_URL) must be an absolute http(s) URL.");
        }
    }

    private static void require(String value, String name) {
        if (!StringUtils.hasText(value)) {
            throw new IllegalStateException(name + " is required when SMTP is configured (APP_MAIL_HOST is set).");
        }
    }
}
