package com.onboardingdiary.config;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.stereotype.Component;

/** Fails startup when email verification is enabled without SMTP (US-40). */
@Component
public class EmailVerificationConfigCheck implements InitializingBean {

    private final SecurityPolicyProperties securityPolicy;
    private final MailProperties mail;

    public EmailVerificationConfigCheck(SecurityPolicyProperties securityPolicy, MailProperties mail) {
        this.securityPolicy = securityPolicy;
        this.mail = mail;
    }

    @Override
    public void afterPropertiesSet() {
        validate(securityPolicy, mail);
    }

    static void validate(SecurityPolicyProperties securityPolicy, MailProperties mail) {
        if (securityPolicy.getEmailVerification().isEnabled() && !mail.isConfigured()) {
            throw new IllegalStateException(
                    "app.security.email-verification.enabled (APP_SECURITY_EMAIL_VERIFICATION_ENABLED) requires SMTP: "
                            + "set app.mail.host (APP_MAIL_HOST) and the related app.mail.* settings.");
        }
    }
}
