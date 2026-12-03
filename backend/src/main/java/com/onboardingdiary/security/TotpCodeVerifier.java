package com.onboardingdiary.security;

import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Locale;
import java.util.Locale;
import java.util.OptionalLong;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.apache.commons.codec.binary.Base32;
import org.springframework.stereotype.Component;

/** RFC 6238 TOTP: HMAC-SHA1, 6 digits, 30 s period, ±1 step drift (Section 15.2). */
@Component
public class TotpCodeVerifier {

    public static final int PERIOD_SECONDS = 30;
    public static final int DIGITS = 6;
    public static final int SECRET_BYTES = 20;
    private static final int DRIFT_STEPS = 1;
    private static final Base32 BASE32 = new Base32();

    private final SecureRandom random = new SecureRandom();

    public String newSecret() {
        byte[] bytes = new byte[SECRET_BYTES];
        random.nextBytes(bytes);
        return BASE32.encodeToString(bytes).replace("=", "");
    }

    public static long stepAt(Instant instant) {
        return Math.floorDiv(instant.getEpochSecond(), PERIOD_SECONDS);
    }

    public String generate(String base32Secret, long step) {
        return generate(BASE32.decode(base32Secret.toUpperCase(Locale.ROOT)), step, DIGITS, "HmacSHA1");
    }

    static String generate(byte[] key, long step, int digits, String algorithm) {
        try {
            Mac mac = Mac.getInstance(algorithm);
            mac.init(new SecretKeySpec(key, algorithm));
            byte[] hash = mac.doFinal(ByteBuffer.allocate(8).putLong(step).array());
            int offset = hash[hash.length - 1] & 0x0f;
            int binary = ((hash[offset] & 0x7f) << 24)
                    | ((hash[offset + 1] & 0xff) << 16)
                    | ((hash[offset + 2] & 0xff) << 8)
                    | (hash[offset + 3] & 0xff);
            int otp = binary % (int) Math.pow(10, digits);
            return String.format(Locale.ROOT, "%0" + digits + "d", otp);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("TOTP generation failed", ex);
        }
    }

    /**
     * Returns the matched time step when {@code code} is valid within ±1 step of {@code now} and later
     * than {@code lastUsedStep}; empty otherwise.
     */
    public OptionalLong verify(String base32Secret, String code, Instant now, long lastUsedStep) {
        String normalized = normalizeCode(code);
        if (normalized == null) {
            return OptionalLong.empty();
        }
        long current = stepAt(now);
        for (long step = current - DRIFT_STEPS; step <= current + DRIFT_STEPS; step++) {
            if (step <= lastUsedStep) {
                continue;
            }
            byte[] expected = generate(base32Secret, step).getBytes();
            if (MessageDigest.isEqual(expected, normalized.getBytes())) {
                return OptionalLong.of(step);
            }
        }
        return OptionalLong.empty();
    }

    static String normalizeCode(String code) {
        if (code == null) {
            return null;
        }
        String digits = code.replaceAll("[\\s-]", "");
        return digits.matches("\\d{" + DIGITS + "}") ? digits : null;
    }

    public String otpauthUri(String issuer, String account, String base32Secret) {
        String label = urlEncode(issuer) + ":" + urlEncode(account);
        return "otpauth://totp/" + label + "?secret=" + base32Secret + "&issuer=" + urlEncode(issuer)
                + "&algorithm=SHA1&digits=" + DIGITS + "&period=" + PERIOD_SECONDS;
    }

    private static String urlEncode(String value) {
        return java.net.URLEncoder.encode(value, java.nio.charset.StandardCharsets.UTF_8).replace("+", "%20");
    }
}
