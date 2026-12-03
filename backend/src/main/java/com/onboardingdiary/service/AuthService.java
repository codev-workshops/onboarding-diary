package com.onboardingdiary.service;

import com.onboardingdiary.config.BusinessTime;
import com.onboardingdiary.domain.AccountStatus;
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
import com.onboardingdiary.dto.LoginVerifyRequest;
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

    @Transactional(rollbackFor = Exception.class)
    public AuthResponse signup(SignupRequest request) {
        if (request.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new BadRequestException("PASSWORD_TOO_LONG", "Password must not exceed 72 bytes.");
        }
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        requireAllowedDomain(normalizedEmail);
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ConflictException("EMAIL_ALREADY_REGISTERED", "An account with this email already exists.");
        }

        Instant now = businessTime.now();

        User user = new User();
        user.setName(request.name().trim());
        user.setEmail(normalizedEmail);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setRole(UserRole.PENDING);
        user.setAccountStatus(AccountStatus.ACTIVE);
        user.setTokensValidAfter(now);

        User saved = userRepository.saveAndFlush(user);
        if (twoFactorService.policyFor(saved) == TotpPolicy.MANDATORY) {
            return challenge(saved, MfaChallengePurpose.FORCED_ENROLLMENT, AuthStatus.ENROLLMENT_REQUIRED);
        }
        String token = jwtService.generateToken(saved, now);
        return new AuthResponse(token, userMapper.toProfileResponse(saved));
    }

    @Transactional(rollbackFor = Exception.class)
    public AuthResponse login(LoginRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        User user = userRepository.findByEmailIgnoreCase(normalizedEmail)
                .orElseThrow(() -> new UnauthorizedException("INVALID_CREDENTIALS", "Invalid email or password."));

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new UnauthorizedException("INVALID_CREDENTIALS", "Invalid email or password.");
        }

        if (user.getAccountStatus() == AccountStatus.DISABLED) {
            throw new ForbiddenException(
                    "ACCOUNT_DISABLED",
                    "Your account has been disabled. Please contact an administrator."
            );
        }

        if (twoFactorService.isActive(user)) {
            return challenge(user, MfaChallengePurpose.LOGIN_VERIFY, AuthStatus.TOTP_REQUIRED);
        }
        if (twoFactorService.policyFor(user) == TotpPolicy.MANDATORY) {
            return challenge(user, MfaChallengePurpose.FORCED_ENROLLMENT, AuthStatus.ENROLLMENT_REQUIRED);
        }
        return authenticated(user);
    }

    /** Second sign-in step (US-33). Wrong codes count against the challenge and commit. */
    @Transactional(rollbackFor = Exception.class, noRollbackFor = CommittingApiException.class)
    public AuthResponse verifyLogin(LoginVerifyRequest request) {
        MfaChallenge challenge = challengeService.requireActive(request.challengeToken(), MfaChallengePurpose.LOGIN_VERIFY);
        User user = activeUser(challenge.getUserId());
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
        AuthResponse response = authenticated(user);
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
        return twoFactorService.revokeAndReissue(user).withRecoveryCodes(codes);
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
        return new AuthResponse(token, userMapper.toProfileResponse(user));
    }

    private long recoveryCodesRemaining(User user) {
        return userMapper.twoFactorStatus(user).recoveryCodesRemaining();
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
