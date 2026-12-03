package com.onboardingdiary.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.onboardingdiary.config.SecurityPolicyProperties;
import com.onboardingdiary.domain.TotpPolicy;
import com.onboardingdiary.domain.UserRole;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import org.apache.commons.codec.binary.Base32;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TwoFactorCryptoTest {

    private final TotpCodeVerifier verifier = new TotpCodeVerifier();

    @ParameterizedTest
    @CsvSource({
            "59, 94287082",
            "1111111109, 07081804",
            "1111111111, 14050471",
            "1234567890, 89005924",
            "2000000000, 69279037",
            "20000000000, 65353130"
    })
    void matchesRfc6238Sha1Vectors(long epochSeconds, String expected) {
        byte[] key = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);
        long step = TotpCodeVerifier.stepAt(Instant.ofEpochSecond(epochSeconds));
        assertThat(TotpCodeVerifier.generate(key, step, 8, "HmacSHA1")).isEqualTo(expected);
        assertThat(TotpCodeVerifier.generate(key, step, 6, "HmacSHA1")).isEqualTo(expected.substring(2));
    }

    @Test
    void generatesAsciiDigitsUnderNonLatinDefaultLocale() {
        java.util.Locale previous = java.util.Locale.getDefault();
        try {
            java.util.Locale.setDefault(java.util.Locale.forLanguageTag("ar-EG-u-nu-arab"));
            byte[] key = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);
            assertThat(TotpCodeVerifier.generate(key, TotpCodeVerifier.stepAt(Instant.ofEpochSecond(59)), 8, "HmacSHA1"))
                    .isEqualTo("94287082");
        } finally {
            java.util.Locale.setDefault(previous);
        }
    }

    @Test
    void verifyAcceptsOneStepDriftAndReturnsMatchedStep() {
        String secret = verifier.newSecret();
        assertThat(new Base32().decode(secret)).hasSize(TotpCodeVerifier.SECRET_BYTES);
        Instant now = Instant.parse("2026-06-01T10:00:15Z");
        long step = TotpCodeVerifier.stepAt(now);

        assertThat(verifier.verify(secret, verifier.generate(secret, step), now, 0)).hasValue(step);
        assertThat(verifier.verify(secret, verifier.generate(secret, step - 1), now, 0)).hasValue(step - 1);
        assertThat(verifier.verify(secret, verifier.generate(secret, step + 1), now, 0)).hasValue(step + 1);
        assertThat(verifier.verify(secret, verifier.generate(secret, step - 2), now, 0)).isEmpty();
        assertThat(verifier.verify(secret, verifier.generate(secret, step + 2), now, 0)).isEmpty();
        String spaced = verifier.generate(secret, step);
        assertThat(verifier.verify(secret, spaced.substring(0, 3) + " " + spaced.substring(3), now, 0)).hasValue(step);
        assertThat(verifier.verify(secret, "12345", now, 0)).isEmpty();
        assertThat(verifier.verify(secret, "abcdef", now, 0)).isEmpty();
        assertThat(verifier.verify(secret, null, now, 0)).isEmpty();
    }

    @Test
    void verifyRejectsReplayedAndEarlierSteps() {
        String secret = verifier.newSecret();
        Instant now = Instant.parse("2026-06-01T10:00:15Z");
        long step = TotpCodeVerifier.stepAt(now);
        assertThat(verifier.verify(secret, verifier.generate(secret, step), now, step)).isEmpty();
        assertThat(verifier.verify(secret, verifier.generate(secret, step - 1), now, step)).isEmpty();
        assertThat(verifier.verify(secret, verifier.generate(secret, step + 1), now, step)).hasValue(step + 1);
    }

    @Test
    void otpauthUriCarriesIssuerAccountAndParameters() {
        String uri = verifier.otpauthUri("Onboarding Diary", "a.b+c@example.com", "ABCDEF");
        assertThat(uri).startsWith("otpauth://totp/Onboarding%20Diary:a.b%2Bc%40example.com?secret=ABCDEF")
                .contains("issuer=Onboarding%20Diary", "algorithm=SHA1", "digits=6", "period=30");
    }

    @Test
    void secretCipherRoundTripsWithRandomIvAndRejectsTamperingOrWrongKey() {
        SecretCipher cipher = new SecretCipher(properties(randomKey()));
        String a = cipher.encrypt("JBSWY3DPEHPK3PXP");
        String b = cipher.encrypt("JBSWY3DPEHPK3PXP");
        assertThat(a).isNotEqualTo(b).doesNotContain("JBSWY3DPEHPK3PXP");
        assertThat(cipher.decrypt(a)).isEqualTo("JBSWY3DPEHPK3PXP");
        assertThat(Base64.getDecoder().decode(a)).hasSize(12 + 16 + 16);

        byte[] raw = Base64.getDecoder().decode(a);
        raw[raw.length - 1] ^= 1;
        String tampered = Base64.getEncoder().encodeToString(raw);
        assertThatThrownBy(() -> cipher.decrypt(tampered)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new SecretCipher(properties(randomKey())).decrypt(a))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageNotContaining("JBSWY3DPEHPK3PXP");
    }

    @ParameterizedTest
    @CsvSource({
            "OPTIONAL, OPTIONAL, OPTIONAL, OPTIONAL",
            "MANDATORY, MANDATORY, MANDATORY, MANDATORY",
            "NOT_AVAILABLE, NOT_AVAILABLE, NOT_AVAILABLE, NOT_AVAILABLE",
            "MANDATORY, OPTIONAL, OPTIONAL, NOT_AVAILABLE",
            "OPTIONAL, MANDATORY, OPTIONAL, NOT_AVAILABLE",
            "OPTIONAL, OPTIONAL, MANDATORY, NOT_AVAILABLE",
            "NOT_AVAILABLE, OPTIONAL, OPTIONAL, NOT_AVAILABLE",
            "OPTIONAL, NOT_AVAILABLE, MANDATORY, NOT_AVAILABLE"
    })
    void resolvesEffectivePolicyPerRoleAndPendingMatrix(
            TotpPolicy admin, TotpPolicy manager, TotpPolicy recruit, TotpPolicy expectedPending) {
        SecurityPolicyProperties props = properties(randomKey());
        props.getTotp().getPolicy().setAdmin(admin);
        props.getTotp().getPolicy().setManager(manager);
        props.getTotp().getPolicy().setRecruit(recruit);
        TotpPolicyResolver resolver = new TotpPolicyResolver(props);
        assertThat(resolver.effectivePolicy(UserRole.ADMIN)).isEqualTo(admin);
        assertThat(resolver.effectivePolicy(UserRole.MANAGER)).isEqualTo(manager);
        assertThat(resolver.effectivePolicy(UserRole.RECRUIT)).isEqualTo(recruit);
        assertThat(resolver.effectivePolicy(UserRole.PENDING)).isEqualTo(expectedPending);
    }

    static String randomKey() {
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        return Base64.getEncoder().encodeToString(key);
    }

    static SecurityPolicyProperties properties(String key) {
        SecurityPolicyProperties props = new SecurityPolicyProperties();
        props.getTotp().setEncryptionKey(key);
        props.validate();
        return props;
    }
}
