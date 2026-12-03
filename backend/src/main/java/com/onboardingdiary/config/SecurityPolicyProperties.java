package com.onboardingdiary.config;

import com.onboardingdiary.domain.TotpPolicy;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import lombok.Getter;
import lombok.Setter;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Deployment security policy (ADR-11): signup domains and TOTP settings, validated at startup. */
@Getter
@Setter
@ConfigurationProperties(prefix = "app.security")
public class SecurityPolicyProperties implements InitializingBean {

    private Signup signup = new Signup();
    private Totp totp = new Totp();
    private EmailVerification emailVerification = new EmailVerification();

    @Getter
    @Setter
    public static class EmailVerification {
        private boolean enabled;
    }

    @Getter
    @Setter
    public static class Signup {
        private String allowedEmailDomains = "";
        private List<String> normalizedDomains = List.of();
    }

    @Getter
    @Setter
    public static class Totp {
        private Policy policy = new Policy();
        private String issuer = "Onboarding-Diary";
        private String encryptionKey = "";
        private String resetEmail = "";

        @Override
        public String toString() {
            return "Totp[policy=" + policy + ", issuer=" + issuer + ", encryptionKey=****]";
        }
    }

    @Getter
    @Setter
    public static class Policy {
        private TotpPolicy admin = TotpPolicy.OPTIONAL;
        private TotpPolicy manager = TotpPolicy.OPTIONAL;
        private TotpPolicy recruit = TotpPolicy.OPTIONAL;

        @Override
        public String toString() {
            return "admin=" + admin + ", manager=" + manager + ", recruit=" + recruit;
        }
    }

    public List<String> allowedEmailDomains() {
        return signup.getNormalizedDomains();
    }

    public byte[] encryptionKeyBytes() {
        return Base64.getDecoder().decode(totp.getEncryptionKey().trim());
    }

    @Override
    public void afterPropertiesSet() {
        validate();
    }

    public void validate() {
        signup.setNormalizedDomains(parseDomains(signup.getAllowedEmailDomains()));
        Policy policy = totp.getPolicy();
        if (policy == null || policy.getAdmin() == null || policy.getManager() == null || policy.getRecruit() == null) {
            throw new IllegalStateException(
                    "app.security.totp.policy.* (APP_SECURITY_TOTP_POLICY_*) must be NOT_AVAILABLE, OPTIONAL or MANDATORY.");
        }
        if (totp.getIssuer() == null || totp.getIssuer().isBlank()) {
            throw new IllegalStateException("app.security.totp.issuer (APP_SECURITY_TOTP_ISSUER) must not be blank.");
        }
        totp.setIssuer(totp.getIssuer().trim());
        String key = totp.getEncryptionKey();
        if (key == null || key.isBlank()) {
            throw new IllegalStateException(
                    "app.security.totp.encryption-key (APP_SECURITY_TOTP_ENCRYPTION_KEY) is required: "
                            + "a Base64-encoded 256-bit key.");
        }
        byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(key.trim());
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException(
                    "app.security.totp.encryption-key (APP_SECURITY_TOTP_ENCRYPTION_KEY) must be valid Base64.");
        }
        if (decoded.length != 32) {
            throw new IllegalStateException(
                    "app.security.totp.encryption-key (APP_SECURITY_TOTP_ENCRYPTION_KEY) must decode to 32 bytes (256 bits).");
        }
        totp.setResetEmail(totp.getResetEmail() == null ? "" : totp.getResetEmail().trim());
    }

    static List<String> parseDomains(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        LinkedHashSet<String> domains = new LinkedHashSet<>();
        for (String part : raw.split(",")) {
            String domain = part.trim().toLowerCase(Locale.ROOT);
            if (domain.isEmpty()) {
                continue;
            }
            if (domain.contains("*") || domain.contains("@") || domain.chars().anyMatch(Character::isWhitespace)) {
                throw new IllegalStateException(
                        "app.security.signup.allowed-email-domains (APP_SECURITY_SIGNUP_ALLOWED_EMAIL_DOMAINS) "
                                + "entries must be plain domains without '*', '@' or spaces; got: " + domain);
            }
            domains.add(domain);
        }
        return List.copyOf(new ArrayList<>(domains));
    }
}
