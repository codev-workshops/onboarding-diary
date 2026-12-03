package com.onboardingdiary.service;

import com.onboardingdiary.config.BusinessTime;
import com.onboardingdiary.config.MailProperties;
import com.onboardingdiary.domain.AccountStatus;
import com.onboardingdiary.domain.PasswordResetToken;
import com.onboardingdiary.domain.User;
import com.onboardingdiary.domain.UserRole;
import com.onboardingdiary.domain.UserTotp;
import com.onboardingdiary.dto.PasswordResetConfirmRequest;
import com.onboardingdiary.dto.PasswordResetLookupResponse;
import com.onboardingdiary.dto.VerificationRequest;
import com.onboardingdiary.exception.BadRequestException;
import com.onboardingdiary.exception.CommittingApiException;
import com.onboardingdiary.exception.NotFoundException;
import com.onboardingdiary.repository.PasswordResetTokenRepository;
import com.onboardingdiary.repository.UserRepository;
import com.onboardingdiary.security.OpaqueToken;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.HtmlUtils;

/** Password reset by email (Section 11.12, ADR-20). */
@Service
@RequiredArgsConstructor
public class PasswordResetService {

    public static final Duration LINK_TTL = Duration.ofMinutes(30);
    public static final Duration REQUEST_INTERVAL = Duration.ofMinutes(1);
    public static final int MAX_REQUESTS_PER_DAY = 5;
    public static final int MAX_CODE_ATTEMPTS = 5;

    static final String LINK_INVALID_MESSAGE = "This password reset link is invalid or has expired. "
            + "Request a new link. Contact an administrator for help if this continues.";

    private final PasswordResetTokenRepository repository;
    private final UserRepository userRepository;
    private final TwoFactorService twoFactorService;
    private final MailGateway mailGateway;
    private final MailProperties mailProperties;
    private final PasswordEncoder passwordEncoder;
    private final BusinessTime businessTime;

    public boolean isAvailable() {
        return mailGateway.isConfigured();
    }

    /** Always completes the same way, whether or not an email is sent (no account enumeration). */
    @Transactional(rollbackFor = Exception.class)
    public void request(String email) {
        requireAvailable();
        String normalized = email.trim().toLowerCase(Locale.ROOT);
        Optional<User> found = userRepository.findByEmailIgnoreCase(normalized).filter(PasswordResetService::eligible);
        if (found.isEmpty()) {
            return;
        }
        User user = userRepository.findByIdForUpdate(found.get().getId()).orElse(null);
        if (user == null || !eligible(user)) {
            return;
        }
        Instant now = businessTime.now();
        LocalDate today = businessTime.today();
        PasswordResetToken row = repository.findByUserIdForUpdate(user.getId()).orElseGet(PasswordResetToken::new);
        boolean sameDay = today.equals(row.getSendsDay());
        if ((row.getLastSentAt() != null && row.getLastSentAt().plus(REQUEST_INTERVAL).isAfter(now))
                || (sameDay && row.getSendsToday() >= MAX_REQUESTS_PER_DAY)) {
            return;
        }
        String token = OpaqueToken.generate();
        row.setUserId(user.getId());
        row.setTokenHash(OpaqueToken.hash(token));
        row.setExpiresAt(now.plus(LINK_TTL));
        row.setFailedCodeAttempts(0);
        row.setLastSentAt(now);
        row.setSendsDay(today);
        row.setSendsToday(sameDay ? row.getSendsToday() + 1 : 1);
        repository.saveAndFlush(row);
        mailGateway.sendAfterCommit(resetMail(user, token));
    }

    @Transactional(readOnly = true)
    public PasswordResetLookupResponse lookup(String token) {
        requireAvailable();
        return live(token, repository.findByTokenHash(hashOrNull(token)))
                .map(row -> new PasswordResetLookupResponse(true, totpRequired(row)))
                .orElse(new PasswordResetLookupResponse(false, false));
    }

    @Transactional(rollbackFor = Exception.class, noRollbackFor = CommittingApiException.class)
    public void confirm(PasswordResetConfirmRequest request) {
        requireAvailable();
        if (request.newPassword().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new BadRequestException("PASSWORD_TOO_LONG", "New password must not exceed 72 bytes.");
        }
        String hash = hashOrNull(request.token());
        // Lock order user -> reset row, matching request().
        UUID userId = repository.findByTokenHash(hash).map(PasswordResetToken::getUserId)
                .orElseThrow(PasswordResetService::linkInvalid);
        User user = userRepository.findByIdForUpdate(userId).orElseThrow(PasswordResetService::linkInvalid);
        PasswordResetToken row = live(request.token(), repository.findByTokenHashForUpdate(hash))
                .filter(r -> r.getUserId().equals(userId))
                .orElseThrow(PasswordResetService::linkInvalid);
        if (twoFactorService.isActive(user)) {
            UserTotp totp = twoFactorService.enrollment(user.getId()).orElseThrow(PasswordResetService::linkInvalid);
            TwoFactorService.VerificationOutcome outcome = twoFactorService.verifyFactor(
                    totp, new VerificationRequest(request.code(), request.recoveryCode()));
            if (outcome == TwoFactorService.VerificationOutcome.MISSING) {
                throw new BadRequestException("VERIFICATION_REQUIRED",
                        "Enter the code from your authenticator app or a recovery code.");
            }
            if (outcome == TwoFactorService.VerificationOutcome.FAILED) {
                throw wrongCode(row);
            }
        }
        Instant now = businessTime.now();
        row.setTokenHash(null);
        repository.saveAndFlush(row);
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        user.setMustChangePassword(false);
        user.setTempPasswordExpiresAt(null);
        user.setPasswordChangedAt(now);
        user.setTokensValidAfter(now.plusMillis(1));
        userRepository.saveAndFlush(user);
        mailGateway.sendAfterCommit(passwordChangedMail(user));
    }

    private CommittingApiException wrongCode(PasswordResetToken row) {
        row.setFailedCodeAttempts(row.getFailedCodeAttempts() + 1);
        boolean exhausted = row.getFailedCodeAttempts() >= MAX_CODE_ATTEMPTS;
        if (exhausted) {
            row.setTokenHash(null);
        }
        repository.saveAndFlush(row);
        return new CommittingApiException(HttpStatus.BAD_REQUEST, exhausted ? "PASSWORD_RESET_LINK_INVALID" : "VERIFICATION_FAILED",
                exhausted ? "Too many incorrect codes. " + LINK_INVALID_MESSAGE : "The code is incorrect. Try again.");
    }

    private Optional<PasswordResetToken> live(String token, Optional<PasswordResetToken> row) {
        Instant now = businessTime.now();
        return row.filter(r -> OpaqueToken.isPlausible(token) && r.getTokenHash() != null
                && r.getExpiresAt() != null && r.getExpiresAt().isAfter(now)
                && userRepository.findById(r.getUserId()).filter(PasswordResetService::eligible).isPresent());
    }

    private boolean totpRequired(PasswordResetToken row) {
        return userRepository.findById(row.getUserId()).map(twoFactorService::isActive).orElse(false);
    }

    private static String hashOrNull(String token) {
        return OpaqueToken.isPlausible(token) ? OpaqueToken.hash(token) : "";
    }

    private static boolean eligible(User user) {
        return user.getAccountStatus() == AccountStatus.ACTIVE && user.getRole() != UserRole.EMAIL_VERIFICATION;
    }

    private void requireAvailable() {
        if (!isAvailable()) {
            throw new NotFoundException("NOT_FOUND", "Password reset is not available.");
        }
    }

    private static BadRequestException linkInvalid() {
        return new BadRequestException("PASSWORD_RESET_LINK_INVALID", LINK_INVALID_MESSAGE);
    }

    private OutgoingMail resetMail(User user, String token) {
        String link = mailProperties.trimmedPublicBaseUrl() + "/reset-password?token="
                + URLEncoder.encode(token, StandardCharsets.UTF_8);
        String text = "Hello " + user.getName() + ",\n\n"
                + "We received a request to reset your Onboarding Diary password. Open this link to choose a new one:\n\n"
                + link + "\n\n"
                + "The link works for 30 minutes and can be used once. If you didn't ask for this, you can ignore this "
                + "email; your password stays the same.\n";
        String html = "<p>Hello " + HtmlUtils.htmlEscape(user.getName()) + ",</p>"
                + "<p>We received a request to reset your Onboarding Diary password.</p>"
                + "<p><a href=\"" + HtmlUtils.htmlEscape(link) + "\">Choose a new password</a></p>"
                + "<p>The link works for 30 minutes and can be used once. If you didn't ask for this, you can ignore "
                + "this email; your password stays the same.</p>";
        return new OutgoingMail(user.getEmail(), "Reset your password", text, html, "Password reset email");
    }

    private OutgoingMail passwordChangedMail(User user) {
        String text = "Hello " + user.getName() + ",\n\n"
                + "Your Onboarding Diary password was just changed and you were signed out everywhere.\n\n"
                + "If this wasn't you, contact an administrator right away.\n";
        String html = "<p>Hello " + HtmlUtils.htmlEscape(user.getName()) + ",</p>"
                + "<p>Your Onboarding Diary password was just changed and you were signed out everywhere.</p>"
                + "<p>If this wasn't you, contact an administrator right away.</p>";
        return new OutgoingMail(user.getEmail(), "Your password was changed", text, html, "Password changed email");
    }
}
