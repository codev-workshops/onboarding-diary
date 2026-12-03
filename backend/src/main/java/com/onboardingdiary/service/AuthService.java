package com.onboardingdiary.service;

import com.onboardingdiary.config.BusinessTime;
import com.onboardingdiary.domain.AccountStatus;
import com.onboardingdiary.domain.EmailVerification;
import com.onboardingdiary.domain.User;
import com.onboardingdiary.domain.UserRole;
import com.onboardingdiary.config.SecurityPolicyProperties;
import com.onboardingdiary.domain.MfaChallenge;
import com.onboardingdiary.domain.MfaChallengePurpose;
import com.onboardingdiary.domain.TotpPolicy;
import com.onboardingdiary.domain.UserTotp;
import com.onboardingdiary.dto.AuthResponse;
import com.onboardingdiary.dto.AuthStatus;
import com.onboardingdiary.dto.ChallengeCodeRequest;
import com.onboardingdiary.dto.ChallengeRequest;
import com.onboardingdiary.dto.LoginPasswordChangeRequest;
import com.onboardingdiary.dto.LoginVerifyRequest;
import com.onboardingdiary.dto.VerifyEmailRequest;
import com.onboardingdiary.dto.TotpSetupResponse;
import com.onboardingdiary.dto.VerificationRequest;
import com.onboardingdiary.exception.ApiException;
import com.onboardingdiary.exception.CommittingApiException;
import com.onboardingdiary.security.SecretCipher;
import java.util.List;
import java.util.OptionalLong;
import com.onboardingdiary.dto.LoginRequest;
import com.onboardingdiary.dto.SignupRequest;
import com.onboardingdiary.exception.BadRequestException;
import com.onboardingdiary.exception.ConflictException;
import com.onboardingdiary.exception.ForbiddenException;
import com.onboardingdiary.exception.NotFoundException;
import com.onboardingdiary.exception.UnauthorizedException;
import com.onboardingdiary.mapper.UserMapper;
import com.onboardingdiary.repository.UserRepository;
import com.onboardingdiary.security.JwtService;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final BusinessTime businessTime;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final UserMapper userMapper;
    private final SecurityPolicyProperties securityPolicy;
    private final TwoFactorService twoFactorService;
    private final MfaChallengeService challengeService;
    private final SecretCipher cipher;
    private final EmailVerificationService emailVerificationService;

    @Transactional(rollbackFor = Exception.class)
    public AuthResponse signup(SignupRequest request) {
        if (request.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new BadRequestException("PASSWORD_TOO_LONG", "Password must not exceed 72 bytes.");
        }
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        requireAllowedDomain(normalizedEmail);
        Instant now = businessTime.now();
        userRepository.findByEmailIgnoreCase(normalizedEmail).ifPresent(existing -> {
            if (!isExpiredUnverified(existing, now)) {
                throw new ConflictException("DUPLICATE_EMAIL", "An account with this email already exists.");
            }
            userRepository.delete(existing);
            userRepository.flush();
        });
        boolean verify = emailVerificationService.isEnabled();

        User user = new User();
        user.setName(request.name().trim());
        user.setEmail(normalizedEmail);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setRole(verify ? UserRole.EMAIL_VERIFICATION : UserRole.PENDING);
        user.setAccountStatus(AccountStatus.ACTIVE);
        user.setTokensValidAfter(now);
        user.setPasswordChangedAt(now);

        User saved = userRepository.saveAndFlush(user);
        if (verify) {
            emailVerificationService.start(saved);
        }
        if (twoFactorService.policyFor(saved) == TotpPolicy.MANDATORY) {
            return challenge(saved, MfaChallengePurpose.FORCED_ENROLLMENT, AuthStatus.ENROLLMENT_REQUIRED);
        }
        return authenticated(saved);
    }

    private boolean isExpiredUnverified(User user, Instant now) {
        Instant expiresAt = userMapper.emailVerificationExpiresAt(user);
        return user.getRole() == UserRole.EMAIL_VERIFICATION && (expiresAt == null || !expiresAt.isAfter(now));
    }

    @Transactional(rollbackFor = Exception.class)
    public AuthResponse login(LoginRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        // Locked so an Admin password change can't land between this check and the challenge it issues.
        User user = userRepository.findIdByEmail(normalizedEmail)
                .flatMap(userRepository::findByIdForUpdate)
                .orElseThrow(() -> new UnauthorizedException("INVALID_CREDENTIALS", "Invalid email or password."));

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())
                || isExpiredUnverified(user, businessTime.now())) {
            throw new UnauthorizedException("INVALID_CREDENTIALS", "Invalid email or password.");
        }

        if (user.getAccountStatus() == AccountStatus.DISABLED) {
            throw new ForbiddenException(
                    "ACCOUNT_DISABLED",
                    "Your account has been disabled. Please contact an administrator."
            );
        }

        requireTemporaryPasswordUnexpired(user);
        if (twoFactorService.isActive(user)) {
            return challenge(user, MfaChallengePurpose.LOGIN_VERIFY, AuthStatus.TOTP_REQUIRED);
        }
        return afterSecondFactor(user);
    }

    /** Steps after password and TOTP: forced password change (ADR-21), then forced enrollment, then a session. */
    private AuthResponse afterSecondFactor(User user) {
        if (user.isMustChangePassword()) {
            return challenge(user, MfaChallengePurpose.PASSWORD_CHANGE, AuthStatus.PASSWORD_CHANGE_REQUIRED);
        }
        if (twoFactorService.policyFor(user) == TotpPolicy.MANDATORY && !twoFactorService.isActive(user)) {
            return challenge(user, MfaChallengePurpose.FORCED_ENROLLMENT, AuthStatus.ENROLLMENT_REQUIRED);
        }
        return authenticated(user);
    }

    private void requireTemporaryPasswordUnexpired(User user) {
        if (user.isMustChangePassword() && user.getTempPasswordExpiresAt() != null
                && !user.getTempPasswordExpiresAt().isAfter(businessTime.now())) {
            throw new UnauthorizedException("TEMPORARY_PASSWORD_EXPIRED",
                    "Your temporary password has expired. Contact an administrator for help.");
        }
    }

    /** Forced password change at sign-in (US-52); no session exists until it completes. */
    @Transactional(rollbackFor = Exception.class)
    public AuthResponse completePasswordChange(LoginPasswordChangeRequest request) {
        if (request.newPassword().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new BadRequestException("PASSWORD_TOO_LONG", "New password must not exceed 72 bytes.");
        }
        MfaChallenge challenge = challengeService.requireActive(
                request.challengeToken(), MfaChallengePurpose.PASSWORD_CHANGE);
        User user = lockedActiveUser(challenge.getUserId());
        challengeService.requireIssuedAfterCutoff(challenge, user.getTokensValidAfter());
        if (!user.isMustChangePassword()) {
            throw MfaChallengeService.invalid();
        }
        requireTemporaryPasswordUnexpired(user);
        if (passwordEncoder.matches(request.newPassword(), user.getPasswordHash())) {
            throw new BadRequestException("PASSWORD_REUSE_NOT_ALLOWED",
                    "Choose a new password that is different from your temporary password.",
                    List.of(new ApiException.FieldErrorDetail("newPassword",
                            "Must be different from your temporary password.")));
        }
        challengeService.consume(challenge);
        Instant now = businessTime.now();
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        user.setMustChangePassword(false);
        user.setTempPasswordExpiresAt(null);
        user.setPasswordChangedAt(now);
        user.setTokensValidAfter(now.plusMillis(1));
        User saved = userRepository.saveAndFlush(user);
        return afterSecondFactor(saved);
    }

    /** Email verification (US-42): own session + live token + account password. */
    @Transactional(rollbackFor = Exception.class, noRollbackFor = CommittingApiException.class)
    public AuthResponse verifyEmail(UUID userId, VerifyEmailRequest request) {
        User user = lockedActiveUser(userId);
        EmailVerification verification = emailVerificationService.requireLiveToken(user, request.token());
        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw emailVerificationService.recordWrongPassword(verification);
        }
        emailVerificationService.consume(verification);
        Instant now = businessTime.now();
        user.setRole(UserRole.PENDING);
        user.setEmailVerifiedAt(now);
        user.setTokensValidAfter(now.plusMillis(1));
        User saved = userRepository.saveAndFlush(user);
        return afterSecondFactor(saved);
    }

    @Transactional(rollbackFor = Exception.class)
    public void resendVerification(UUID userId) {
        emailVerificationService.resend(lockedActiveUser(userId));
    }

    /** Second sign-in step (US-33). Wrong codes count against the challenge and commit. */
    @Transactional(rollbackFor = Exception.class, noRollbackFor = CommittingApiException.class)
    public AuthResponse verifyLogin(LoginVerifyRequest request) {
        MfaChallenge challenge = challengeService.requireActive(request.challengeToken(), MfaChallengePurpose.LOGIN_VERIFY);
        User user = lockedActiveUser(challenge.getUserId());
        challengeService.requireIssuedAfterCutoff(challenge, user.getTokensValidAfter());
        if (!twoFactorService.isActive(user)) {
            throw MfaChallengeService.invalid();
        }
        UserTotp totp = twoFactorService.enrollment(user.getId()).orElseThrow(MfaChallengeService::invalid);
        TwoFactorService.VerificationOutcome outcome = twoFactorService.verifyFactor(
                totp, new VerificationRequest(request.code(), request.recoveryCode()));
        if (outcome == TwoFactorService.VerificationOutcome.MISSING) {
            throw new BadRequestException("VERIFICATION_REQUIRED",
                    "Enter the code from your authenticator app or a recovery code.");
        }
        if (outcome == TwoFactorService.VerificationOutcome.FAILED) {
            throw challengeService.wrongCode(challenge);
        }
        challengeService.consume(challenge);
        AuthResponse response = afterSecondFactor(user);
        return outcome == TwoFactorService.VerificationOutcome.RECOVERY_CODE
                ? response.withRecoveryCodesRemaining(recoveryCodesRemaining(user))
                : response;
    }

    /** Forced enrollment, step 1 (US-32): a new secret held on the challenge until confirmed. */
    @Transactional(rollbackFor = Exception.class)
    public TotpSetupResponse startForcedEnrollment(ChallengeRequest request) {
        MfaChallenge challenge = challengeService.requireActive(
                request.challengeToken(), MfaChallengePurpose.FORCED_ENROLLMENT);
        User user = activeUser(challenge.getUserId());
        challengeService.requireIssuedAfterCutoff(challenge, user.getTokensValidAfter());
        String secret = twoFactorService.newSecret();
        challengeService.setPendingSecret(challenge, cipher.encrypt(secret));
        return twoFactorService.setupFor(user, secret, challenge.getExpiresAt());
    }

    /** Forced enrollment, step 2: creates the enrollment and 10 recovery codes, then signs in. */
    @Transactional(rollbackFor = Exception.class, noRollbackFor = CommittingApiException.class)
    public AuthResponse confirmForcedEnrollment(ChallengeCodeRequest request) {
        MfaChallenge challenge = challengeService.requireActive(
                request.challengeToken(), MfaChallengePurpose.FORCED_ENROLLMENT);
        User user = activeUser(challenge.getUserId());
        challengeService.requireIssuedAfterCutoff(challenge, user.getTokensValidAfter());
        if (challenge.getPendingSecretEncrypted() == null) {
            throw TwoFactorService.setupExpired();
        }
        if (twoFactorService.enrollment(user.getId()).isPresent()) {
            throw new ConflictException("TOTP_ALREADY_ENROLLED", "Two-factor authentication is already turned on.");
        }
        String secret = cipher.decrypt(challenge.getPendingSecretEncrypted());
        OptionalLong step = twoFactorService.verifyAgainst(secret, request.code());
        if (step.isEmpty()) {
            throw challengeService.wrongCode(challenge);
        }
        challengeService.consume(challenge);
        List<String> codes = twoFactorService.completeEnrollment(user.getId(), secret, step.getAsLong());
        AuthResponse response = twoFactorService.revokeAndReissue(user).withRecoveryCodes(codes);
        userRepository.recordLogin(user.getId(), businessTime.now());
        return response;
    }

    private AuthResponse challenge(User user, MfaChallengePurpose purpose, AuthStatus status) {
        MfaChallengeService.Issued issued = challengeService.issue(user.getId(), purpose);
        return AuthResponse.challenge(status, issued.token(), issued.expiresAt());
    }

    private AuthResponse authenticated(User user) {
        Instant now = businessTime.now();
        Instant validAfter = user.getTokensValidAfter().truncatedTo(ChronoUnit.MILLIS);
        Instant issuedAt = now.isBefore(validAfter) ? validAfter : now;
        String token = jwtService.generateToken(user, issuedAt);
        userRepository.recordLogin(user.getId(), now);
        return new AuthResponse(token, userMapper.toProfileResponse(user));
    }

    private long recoveryCodesRemaining(User user) {
        return userMapper.twoFactorStatus(user).recoveryCodesRemaining();
    }

    /** Lock order user -> verification row, matching the Admin resend path. */
    private User lockedActiveUser(UUID userId) {
        userRepository.findByIdForUpdate(userId).orElseThrow(MfaChallengeService::invalid);
        return activeUser(userId);
    }

    private User activeUser(UUID userId) {
        User user = userRepository.findWithRelationsById(userId).orElseThrow(MfaChallengeService::invalid);
        if (user.getAccountStatus() == AccountStatus.DISABLED) {
            throw new ForbiddenException(
                    "ACCOUNT_DISABLED",
                    "Your account has been disabled. Please contact an administrator."
            );
        }
        return user;
    }

    private void requireAllowedDomain(String email) {
        List<String> allowed = securityPolicy.allowedEmailDomains();
        if (allowed.isEmpty()) {
            return;
        }
        String domain = email.substring(email.lastIndexOf('@') + 1);
        if (!allowed.contains(domain)) {
            throw new BadRequestException("EMAIL_DOMAIN_NOT_ALLOWED",
                    "Sign-up is limited to these email domains: " + String.join(", ", allowed) + ".",
                    List.of(new ApiException.FieldErrorDetail("email",
                            "Use an email address from: " + String.join(", ", allowed) + ".")));
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void logout(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new NotFoundException("USER_NOT_FOUND", "User account not found."));
        user.setTokensValidAfter(businessTime.now().plusMillis(1));
        userRepository.saveAndFlush(user);
    }
}
