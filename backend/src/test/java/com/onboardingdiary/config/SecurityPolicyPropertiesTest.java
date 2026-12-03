package com.onboardingdiary.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.onboardingdiary.domain.TotpPolicy;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class SecurityPolicyPropertiesTest {

    private static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(SecurityPolicyConfig.class)
            .withPropertyValues("app.security.totp.encryption-key=" + KEY);

    @Test
    void defaultsAreOptionalForEveryRoleWithDefaultIssuerAndNoDomainLimit() {
        runner.run(ctx -> {
            SecurityPolicyProperties props = ctx.getBean(SecurityPolicyProperties.class);
            assertThat(props.getTotp().getPolicy().getAdmin()).isEqualTo(TotpPolicy.OPTIONAL);
            assertThat(props.getTotp().getPolicy().getManager()).isEqualTo(TotpPolicy.OPTIONAL);
            assertThat(props.getTotp().getPolicy().getRecruit()).isEqualTo(TotpPolicy.OPTIONAL);
            assertThat(props.getTotp().getIssuer()).isEqualTo("Onboarding-Diary");
            assertThat(props.allowedEmailDomains()).isEmpty();
            assertThat(props.getTotp().toString()).doesNotContain(KEY);
        });
    }

    @Test
    void bindsPoliciesAndNormalizesDomains() {
        runner.withPropertyValues(
                        "app.security.totp.policy.admin=MANDATORY",
                        "app.security.totp.policy.manager=NOT_AVAILABLE",
                        "app.security.signup.allowed-email-domains= Example.COM, ,acme.io,example.com ")
                .run(ctx -> {
                    SecurityPolicyProperties props = ctx.getBean(SecurityPolicyProperties.class);
                    assertThat(props.getTotp().getPolicy().getAdmin()).isEqualTo(TotpPolicy.MANDATORY);
                    assertThat(props.getTotp().getPolicy().getManager()).isEqualTo(TotpPolicy.NOT_AVAILABLE);
                    assertThat(props.allowedEmailDomains()).containsExactly("example.com", "acme.io");
                });
    }

    @Test
    void invalidPolicyFailsStartup() {
        runner.withPropertyValues("app.security.totp.policy.recruit=SOMETIMES")
                .run(ctx -> assertThat(ctx).hasFailed());
    }

    @ParameterizedTest
    @ValueSource(strings = {"*.example.com", "user@example.com", "exa mple.com"})
    void invalidDomainEntriesFailStartup(String domain) {
        runner.withPropertyValues("app.security.signup.allowed-email-domains=acme.io," + domain)
                .run(ctx -> assertThat(ctx).hasFailed()
                        .getFailure().hasStackTraceContaining("APP_SECURITY_SIGNUP_ALLOWED_EMAIL_DOMAINS"));
    }

    @Test
    void encryptionKeyMustBePresentBase64And256Bits() {
        new ApplicationContextRunner().withUserConfiguration(SecurityPolicyConfig.class)
                .run(ctx -> assertThat(ctx).hasFailed()
                        .getFailure().hasStackTraceContaining("APP_SECURITY_TOTP_ENCRYPTION_KEY"));
        runner.withPropertyValues("app.security.totp.encryption-key=not base64!")
                .run(ctx -> assertThat(ctx).hasFailed());
        runner.withPropertyValues("app.security.totp.encryption-key=" + Base64.getEncoder().encodeToString(new byte[16]))
                .run(ctx -> assertThat(ctx).hasFailed().getFailure().hasStackTraceContaining("32 bytes"));
    }

    @Test
    void blankIssuerFailsValidation() {
        SecurityPolicyProperties props = new SecurityPolicyProperties();
        props.getTotp().setEncryptionKey(KEY);
        props.getTotp().setIssuer("  ");
        assertThatThrownBy(props::validate).hasMessageContaining("APP_SECURITY_TOTP_ISSUER");
    }
}
