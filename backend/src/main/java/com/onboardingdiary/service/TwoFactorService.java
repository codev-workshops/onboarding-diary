package com.onboardingdiary.service;

import com.onboardingdiary.config.BusinessTime;
import com.onboardingdiary.config.SecurityPolicyProperties;
import com.onboardingdiary.domain.TotpPolicy;
import com.onboardingdiary.domain.User;
import com.onboardingdiary.domain.UserTotp;
import com.onboardingdiary.dto.AdminTotpResetRequest;
import com.onboardingdiary.dto.AuthResponse;
import com.onboardingdiary.dto.RecoveryCodesResponse;
import com.onboardingdiary.dto.TotpSetupResponse;
import com.onboardingdiary.dto.TwoFactorStatusResponse;
import com.onboardingdiary.dto.VerificationRequest;
import com.onboardingdiary.exception.BadRequestException;
import com.onboardingdiary.exception.CommittingApiException;
import com.onboardingdiary.exception.ConflictException;
import com.onboardingdiary.exception.ForbiddenException;
import com.onboardingdiary.exception.NotFoundException;
import com.onboardingdiary.mapper.UserMapper;
import com.onboardingdiary.repository.UserRepository;
import com.onboardingdiary.repository.UserTotpRepository;
import com.onboardingdiary.security.JwtService;
import com.onboardingdiary.security.SecretCipher;
import com.onboardingdiary.security.TotpCodeVerifier;
import com.onboardingdiary.security.TotpPolicyResolver;
import jakarta.persistence.EntityManager;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Account TOTP management and the shared step-up check (Sections 11.3.2–11.3.4, 15.6). */
@Service
@RequiredArgsConstructor
public class TwoFactorService {

    public static final Duration SETUP_TTL = Duration.ofMinutes(10);
    public static final int MAX_STEP_UP_FAILURES = 5;
    static final String INVALID_CODE = "The verification code is invalid or has expired.";

    private final UserRepository userRepository;
    private final UserTotpRepository totpRepository;
    private final EntityManager entityManager;
    private final RecoveryCodeService recoveryCodeService;
    private final TotpPolicyResolver policyResolver;
    private final TotpCodeVerifier codeVerifier;
    private final SecretCipher cipher;
    private final SecurityPolicyProperties properties;
    private final BusinessTime businessTime;
    private final JwtService jwtService;
    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;

    // ---- status ----

    public TotpPolicy policyFor(User user) {
        return policyResolver.effectivePolicy(user.getRole());
    }

    public Optional<UserTotp> enrollment(UUID userId) {
        return totpRepository.findByUserId(userId).filter(UserTotp::isEnrolled);
    }

    /** Enrolled and not dormant (Section 15.4). */
    public boolean isActive(User user) {
        return policyFor(user) != TotpPolicy.NOT_AVAILABLE && enrollment(user.getId()).isPresent();
    }

    public TwoFactorStatusResponse status(User user) {
        return userMapper.twoFactorStatus(user);
    }

    // ---- setup helpers shared with forced enrollment ----

    public TotpSetupResponse setupFor(User user, String secret, Instant expiresAt) {
        String uri = codeVerifier.otpauthUri(properties.getTotp().getIssuer(), user.getEmail(), secret);
        return new TotpSetupResponse(uri, secret, expiresAt);
    }

    public String newSecret() {
        return codeVerifier.newSecret();
    }

    public OptionalLong verifyAgainst(String secret, String code) {
        return codeVerifier.verify(secret, code, businessTime.now(), Long.MIN_VALUE);
    }

    /** Creates or replaces the enrollment with {@code secret}; returns new recovery codes. */
    public List<String> completeEnrollment(UUID userId, String secret, long acceptedStep) {
        UserTotp totp = totpRepository.findByUserId(userId).orElseGet(UserTotp::new);
        totp.setUserId(userId);
        totp.setSecretEncrypted(cipher.encrypt(secret));
        totp.setEnrolledAt(businessTime.now());
        totp.setLastUsedStep(acceptedStep);
        totp.setStepUpFailures(0);
        totp.clearPending();
        totpRepository.saveAndFlush(totp);
        return recoveryCodeService.regenerate(userId);
    }

    /** Verifies a TOTP (with replay guard) or recovery code against an active enrollment. */
    public VerificationOutcome verifyFactor(UserTotp totp, VerificationRequest verification) {
        if (hasText(verification.code())) {
            OptionalLong step = codeVerifier.verify(
                    cipher.decrypt(totp.getSecretEncrypted()), verification.code(), businessTime.now(), totp.getLastUsedStep());
            if (step.isPresent() && totpRepository.advanceLastUsedStep(
                    totp.getId(), totp.getSecretEncrypted(), step.getAsLong()) == 1) {
                entityManager.refresh(totp);
                return VerificationOutcome.TOTP;
            }
            return VerificationOutcome.FAILED;
        }
        if (hasText(verification.recoveryCode())) {
            return recoveryCodeService.consume(totp.getUserId(), verification.recoveryCode())
                    ? VerificationOutcome.RECOVERY_CODE
                    : VerificationOutcome.FAILED;
        }
        return VerificationOutcome.MISSING;
    }

    public enum VerificationOutcome { TOTP, RECOVERY_CODE, FAILED, MISSING }

    /**
     * Step-up for authenticated actions (Section 11.3.4 items 2–4). Missing → {@code 400 VERIFICATION_REQUIRED};
     * wrong → {@code 400 VERIFICATION_FAILED}; the 5th consecutive failure revokes all sessions
     * ({@code 401 SESSION_REVOKED}). Callers must not roll back on {@link CommittingApiException}.
     */
    public void requireStepUp(User user, VerificationRequest verification) {
        UserTotp totp = enrollment(user.getId()).orElseThrow(() -> notEnrolled());
        VerificationOutcome outcome = verifyFactor(totp, verification == null ? VerificationRequest.empty() : verification);
        if (outcome == VerificationOutcome.MISSING) {
            throw new BadRequestException("VERIFICATION_REQUIRED",
                    "Enter the code from your authenticator app or a recovery code.");
        }
        if (outcome == VerificationOutcome.FAILED) {
            throw recordFailure(user, totp);
        }
        if (totpRepository.resetStepUpFailures(totp.getId(), 1) == 1) {
            entityManager.refresh(totp);
        }
    }

    /**
     * Atomically counts a wrong authenticated-action code; the 5th revokes every session
     * ({@code 401 SESSION_REVOKED}), earlier ones are {@code 400 VERIFICATION_FAILED}.
     */
    private CommittingApiException recordFailure(User user, UserTotp totp) {
        totpRepository.incrementStepUpFailures(totp.getId());
        entityManager.refresh(totp);
        if (totpRepository.findStepUpFailures(totp.getId()) >= MAX_STEP_UP_FAILURES
                && totpRepository.resetStepUpFailures(totp.getId(), MAX_STEP_UP_FAILURES) == 1) {
            user.setTokensValidAfter(businessTime.now().plusMillis(1));
            userRepository.saveAndFlush(user);
            return new CommittingApiException(HttpStatus.UNAUTHORIZED, "SESSION_REVOKED",
                    "Too many incorrect codes. You have been signed out on all devices.");
        }
        return new CommittingApiException(HttpStatus.BAD_REQUEST, "VERIFICATION_FAILED", INVALID_CODE);
    }

    /** Revokes every existing session and returns a fresh token for the acting user. */
    public AuthResponse revokeAndReissue(User user) {
        Instant cutoff = businessTime.now().plusMillis(1);
        user.setTokensValidAfter(cutoff);
        User saved = userRepository.saveAndFlush(user);
        return new AuthResponse(jwtService.generateToken(saved, cutoff), userMapper.toProfileResponse(saved));
    }

    public void removeEnrollment(UUID userId) {
        totpRepository.deleteByUserIdBulk(userId);
        recoveryCodeService.deleteAll(userId);
    }

    // ---- account endpoints ----

    @Transactional(rollbackFor = Exception.class)
    public TotpSetupResponse startEnrollment(UUID userId) {
        User user = loadUser(userId);
        requireAvailable(user);
        if (enrollment(userId).isPresent()) {
            throw new ConflictException("TOTP_ALREADY_ENROLLED", "Two-factor authentication is already turned on.");
        }
        return startPendingSetup(user);
    }

    @Transactional(rollbackFor = Exception.class)
    public AuthResponse confirmEnrollment(UUID userId, String code) {
        User user = loadUser(userId);
        requireAvailable(user);
        UserTotp totp = totpRepository.findByUserId(userId).orElseThrow(TwoFactorService::setupExpired);
        if (totp.isEnrolled()) {
            throw new ConflictException("TOTP_ALREADY_ENROLLED", "Two-factor authentication is already turned on.");
        }
        String secret = requirePendingSecret(totp);
        OptionalLong step = verifyAgainst(secret, code);
        if (step.isEmpty()) {
            throw new BadRequestException("VERIFICATION_FAILED", INVALID_CODE);
        }
        List<String> codes = completeEnrollment(userId, secret, step.getAsLong());
        return revokeAndReissue(user).withRecoveryCodes(codes);
    }

    @Transactional(rollbackFor = Exception.class, noRollbackFor = CommittingApiException.class)
    public TotpSetupResponse startDeviceChange(UUID userId, VerificationRequest verification) {
        User user = loadUser(userId);
        requireAvailable(user);
        requireStepUp(user, verification);
        return startPendingSetup(user);
    }

    @Transactional(rollbackFor = Exception.class, noRollbackFor = CommittingApiException.class)
    public AuthResponse confirmDeviceChange(UUID userId, String code) {
        User user = loadUser(userId);
        requireAvailable(user);
        UserTotp totp = enrollment(userId).orElseThrow(TwoFactorService::notEnrolled);
        String secret = requirePendingSecret(totp);
        OptionalLong step = verifyAgainst(secret, code);
        if (step.isEmpty()) {
            throw recordFailure(user, totp);
        }
        totp.setSecretEncrypted(cipher.encrypt(secret));
        totp.setLastUsedStep(step.getAsLong());
        totp.setStepUpFailures(0);
        totp.clearPending();
        totpRepository.saveAndFlush(totp);
        return revokeAndReissue(user);
    }

    @Transactional(rollbackFor = Exception.class, noRollbackFor = CommittingApiException.class)
    public RecoveryCodesResponse regenerateRecoveryCodes(UUID userId, VerificationRequest verification) {
        User user = loadUser(userId);
        requireAvailable(user);
        requireStepUp(user, verification);
        return new RecoveryCodesResponse(recoveryCodeService.regenerate(userId));
    }

    @Transactional(rollbackFor = Exception.class, noRollbackFor = CommittingApiException.class)
    public AuthResponse unenroll(UUID userId, VerificationRequest verification) {
        User user = loadUser(userId);
        TotpPolicy policy = requireAvailable(user);
        if (policy == TotpPolicy.MANDATORY) {
            throw new ConflictException("TOTP_UNENROLL_NOT_ALLOWED",
                    "Two-factor authentication is required for your role and cannot be turned off.");
        }
        requireStepUp(user, verification);
        removeEnrollment(userId);
        return revokeAndReissue(user);
    }

    // ---- Admin reset (US-38) ----

    @Transactional(rollbackFor = Exception.class, noRollbackFor = CommittingApiException.class)
    public void adminReset(UUID adminId, UUID targetId, AdminTotpResetRequest request) {
        if (adminId.equals(targetId)) {
            throw new ConflictException("TOTP_SELF_RESET_NOT_ALLOWED",
                    "You can't reset your own two-factor authentication. Turn it off from your Account page instead.");
        }
        User admin = loadUser(adminId);
        User target = userRepository.findByIdForUpdate(targetId)
                .orElseThrow(() -> new NotFoundException("USER_NOT_FOUND", "User account not found."));
        requireAdminReauthentication(admin, request.code(), request.recoveryCode(), request.password());
        if (enrollment(targetId).isEmpty()) {
            throw notEnrolled();
        }
        removeEnrollment(targetId);
        target.setTokensValidAfter(businessTime.now().plusMillis(1));
        userRepository.saveAndFlush(target);
    }

    /** Admin security actions (Section 11.3.5): own TOTP/recovery code when enrolled, otherwise own password. */
    public void requireAdminReauthentication(User admin, String code, String recoveryCode, String password) {
        if (isActive(admin)) {
            requireStepUp(admin, new VerificationRequest(code, recoveryCode));
        } else if (password == null || password.isBlank()) {
            throw new BadRequestException("VERIFICATION_REQUIRED", "Enter your password to confirm.");
        } else if (!passwordEncoder.matches(password, admin.getPasswordHash())) {
            throw new BadRequestException("VERIFICATION_FAILED", "Your password is incorrect.");
        }
    }

    public User loadActor(UUID userId) {
        return loadUser(userId);
    }

    // ---- internals ----

    private TotpSetupResponse startPendingSetup(User user) {
        UserTotp totp = totpRepository.findByUserId(user.getId()).orElseGet(UserTotp::new);
        totp.setUserId(user.getId());
        String secret = newSecret();
        Instant expiresAt = businessTime.now().plus(SETUP_TTL);
        totp.setPendingSecretEncrypted(cipher.encrypt(secret));
        totp.setPendingExpiresAt(expiresAt);
        totpRepository.saveAndFlush(totp);
        return setupFor(user, secret, expiresAt);
    }

    private String requirePendingSecret(UserTotp totp) {
        if (totp.getPendingSecretEncrypted() == null
                || totp.getPendingExpiresAt() == null
                || !totp.getPendingExpiresAt().isAfter(businessTime.now())) {
            throw setupExpired();
        }
        return cipher.decrypt(totp.getPendingSecretEncrypted());
    }

    private TotpPolicy requireAvailable(User user) {
        TotpPolicy policy = policyFor(user);
        if (policy == TotpPolicy.NOT_AVAILABLE) {
            throw new ForbiddenException("TOTP_NOT_AVAILABLE",
                    "Two-factor authentication is not available for your role.");
        }
        return policy;
    }

    private User loadUser(UUID userId) {
        return userRepository.findWithRelationsById(userId)
                .orElseThrow(() -> new NotFoundException("USER_NOT_FOUND", "User account not found."));
    }

    static ConflictException notEnrolled() {
        return new ConflictException("TOTP_NOT_ENROLLED", "Two-factor authentication is not turned on.");
    }

    static ConflictException setupExpired() {
        return new ConflictException("TOTP_SETUP_EXPIRED",
                "This setup has expired. Start again to get a new QR code.");
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
