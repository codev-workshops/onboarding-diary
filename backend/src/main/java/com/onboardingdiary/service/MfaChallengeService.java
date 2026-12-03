package com.onboardingdiary.service;

import com.onboardingdiary.config.BusinessTime;
import com.onboardingdiary.domain.MfaChallenge;
import com.onboardingdiary.domain.MfaChallengePurpose;
import com.onboardingdiary.exception.CommittingApiException;
import com.onboardingdiary.exception.UnauthorizedException;
import com.onboardingdiary.repository.MfaChallengeRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/** Issues and validates single-use login challenges (ADR-12): 5 minutes, 5 wrong codes. */
@Service
@RequiredArgsConstructor
public class MfaChallengeService {

    public static final Duration TTL = Duration.ofMinutes(5);
    public static final Duration PASSWORD_CHANGE_TTL = Duration.ofMinutes(10);
    public static final int MAX_ATTEMPTS = 5;
    static final String INVALID_MESSAGE = "Your sign-in session has expired. Please sign in again.";

    private final MfaChallengeRepository repository;
    private final BusinessTime businessTime;
    private final SecureRandom random = new SecureRandom();

    public record Issued(String token, Instant expiresAt) {
    }

    public Issued issue(UUID userId, MfaChallengePurpose purpose) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Instant now = businessTime.now();
        MfaChallenge challenge = new MfaChallenge();
        challenge.setUserId(userId);
        challenge.setTokenHash(hash(token));
        challenge.setPurpose(purpose);
        challenge.setCreatedAt(now);
        challenge.setExpiresAt(now.plus(purpose == MfaChallengePurpose.PASSWORD_CHANGE ? PASSWORD_CHANGE_TTL : TTL));
        repository.save(challenge);
        return new Issued(token, challenge.getExpiresAt());
    }

    /** Active challenge for {@code purpose}, or {@code 401 MFA_CHALLENGE_INVALID}. */
    public MfaChallenge requireActive(String token, MfaChallengePurpose purpose) {
        if (token == null || token.isBlank()) {
            throw invalid();
        }
        MfaChallenge challenge = repository.findByTokenHash(hash(token.trim())).orElseThrow(MfaChallengeService::invalid);
        if (challenge.getPurpose() != purpose
                || challenge.getConsumedAt() != null
                || challenge.getFailedAttempts() >= MAX_ATTEMPTS
                || !challenge.getExpiresAt().isAfter(businessTime.now())) {
            throw invalid();
        }
        return challenge;
    }

    /** Counts a wrong code and throws; the counter commits with the caller's transaction. */
    public CommittingApiException wrongCode(MfaChallenge challenge) {
        if (repository.incrementFailedAttempts(challenge.getId(), MAX_ATTEMPTS) != 1) {
            return new CommittingApiException(HttpStatus.UNAUTHORIZED, "MFA_CHALLENGE_INVALID", INVALID_MESSAGE);
        }
        if (repository.findFailedAttempts(challenge.getId()) >= MAX_ATTEMPTS) {
            return new CommittingApiException(HttpStatus.UNAUTHORIZED, "MFA_CHALLENGE_INVALID",
                    "Too many incorrect codes. Please sign in again.");
        }
        return new CommittingApiException(HttpStatus.UNAUTHORIZED, "TOTP_CODE_INVALID",
                "The verification code is invalid or has expired.");
    }

    public void consume(MfaChallenge challenge) {
        if (repository.consume(challenge.getId(), businessTime.now(), MAX_ATTEMPTS) != 1) {
            throw invalid();
        }
    }

    /** Challenges issued before the user's session cutoff (password change, revocation) are dead. */
    public void requireIssuedAfterCutoff(MfaChallenge challenge, Instant tokensValidAfter) {
        if (tokensValidAfter != null && challenge.getCreatedAt().plusMillis(1).isBefore(tokensValidAfter)) {
            throw invalid();
        }
    }

    public void setPendingSecret(MfaChallenge challenge, String encryptedSecret) {
        if (repository.setPendingSecret(challenge.getId(), encryptedSecret) != 1) {
            throw invalid();
        }
        challenge.setPendingSecretEncrypted(encryptedSecret);
    }

    static UnauthorizedException invalid() {
        return new UnauthorizedException("MFA_CHALLENGE_INVALID", INVALID_MESSAGE);
    }

    static String hash(String token) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
