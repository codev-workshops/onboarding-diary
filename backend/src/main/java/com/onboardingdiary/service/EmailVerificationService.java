package com.onboardingdiary.service;

import com.onboardingdiary.config.BusinessTime;
import com.onboardingdiary.config.MailProperties;
import com.onboardingdiary.config.SecurityPolicyProperties;
import com.onboardingdiary.domain.EmailVerification;
import com.onboardingdiary.domain.User;
import com.onboardingdiary.domain.UserRole;
import com.onboardingdiary.exception.ApiException;
import com.onboardingdiary.exception.BadRequestException;
import com.onboardingdiary.exception.CommittingApiException;
import com.onboardingdiary.exception.ConflictException;
import com.onboardingdiary.repository.EmailVerificationRepository;
import com.onboardingdiary.security.OpaqueToken;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

/** Email verification tokens, sending and resend limits (Section 11.7, ADR-16/17). */
@Service
@RequiredArgsConstructor
public class EmailVerificationService {

    public static final Duration ACCOUNT_TTL = Duration.ofHours(24);
    public static final Duration RESEND_INTERVAL = Duration.ofMinutes(1);
    public static final int MAX_SENDS_PER_DAY = 5;
    public static final int MAX_PASSWORD_ATTEMPTS = 5;

    static final String SIGNUP_FAILURE_MESSAGE = "We couldn't send your verification email right now, so your account "
            + "was not created. Please try again in a few minutes. Contact an administrator for help if this continues.";
    static final String RESEND_FAILURE_MESSAGE = "We couldn't send the verification email right now. Please try again "
            + "in a few minutes. Contact an administrator for help if this continues.";
    static final String LINK_INVALID_MESSAGE = "This verification link is invalid or has expired. "
            + "Send a new link from your Account page.";

    private static final DateTimeFormatter EXPIRY_FORMAT =
            DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm 'UTC'", Locale.ENGLISH).withZone(ZoneOffset.UTC);

    private final EmailVerificationRepository repository;
    private final SecurityPolicyProperties securityPolicy;
    private final MailProperties mailProperties;
    private final MailGateway mailGateway;
    private final BusinessTime businessTime;

    public boolean isEnabled() {
        return securityPolicy.getEmailVerification().isEnabled() && mailGateway.isConfigured();
    }

    /** Creates the verification row with the fixed 24 h deadline and sends the first link (inside signup). */
    public void start(User user) {
        Instant now = businessTime.now();
        EmailVerification verification = repository.findByUserIdForUpdate(user.getId()).orElseGet(EmailVerification::new);
        verification.setUserId(user.getId());
        verification.setExpiresAt(now.plus(ACCOUNT_TTL));
        verification.setSendsToday(0);
        verification.setSendsDay(null);
        sendLink(user, verification, now, SIGNUP_FAILURE_MESSAGE);
    }

    /** Resend for the user or an Admin; limits are shared and the deadline is not extended (US-43). */
    public void resend(User user) {
        if (user.getRole() != UserRole.EMAIL_VERIFICATION) {
            throw new ConflictException("EMAIL_ALREADY_VERIFIED", "This email address is already verified.");
        }
        if (!isEnabled()) {
            throw new ConflictException("EMAIL_VERIFICATION_DISABLED",
                    "Verification emails can't be sent right now. Contact an administrator for help.");
        }
        Instant now = businessTime.now();
        EmailVerification verification = repository.findByUserIdForUpdate(user.getId())
                .orElseThrow(() -> new BadRequestException("VERIFICATION_LINK_INVALID", LINK_INVALID_MESSAGE));
        if (!verification.getExpiresAt().isAfter(now)) {
            throw new BadRequestException("VERIFICATION_LINK_INVALID",
                    "This account's verification period has ended. Please sign up again.");
        }
        if (verification.getLastSentAt() != null && verification.getLastSentAt().plus(RESEND_INTERVAL).isAfter(now)) {
            long seconds = Math.max(1, Duration.between(now, verification.getLastSentAt().plus(RESEND_INTERVAL)).toSeconds());
            throw limited("Please wait " + seconds + " seconds before sending another verification email.");
        }
        LocalDate today = businessTime.today();
        if (today.equals(verification.getSendsDay()) && verification.getSendsToday() >= MAX_SENDS_PER_DAY) {
            throw limited("You've reached the limit of " + MAX_SENDS_PER_DAY
                    + " verification emails for today. Please try again tomorrow.");
        }
        sendLink(user, verification, now, RESEND_FAILURE_MESSAGE);
    }

    /**
     * Checks the token belongs to {@code user} and is live. Returns the locked row; the caller checks the password
     * and either {@link #recordWrongPassword} or {@link #consume}.
     */
    public EmailVerification requireLiveToken(User user, String token) {
        if (user.getRole() != UserRole.EMAIL_VERIFICATION) {
            throw new ConflictException("EMAIL_ALREADY_VERIFIED", "This email address is already verified.");
        }
        if (!OpaqueToken.isPlausible(token)) {
            throw linkInvalid();
        }
        EmailVerification verification = repository.findByUserIdForUpdate(user.getId()).orElseThrow(this::linkInvalid);
        if (verification.getTokenHash() == null
                || !verification.getTokenHash().equals(OpaqueToken.hash(token))
                || !verification.getExpiresAt().isAfter(businessTime.now())) {
            throw linkInvalid();
        }
        return verification;
    }

    /** Counts a wrong password; the fifth invalidates the link. Returned exception commits the count. */
    public CommittingApiException recordWrongPassword(EmailVerification verification) {
        verification.setFailedPasswordAttempts(verification.getFailedPasswordAttempts() + 1);
        boolean exhausted = verification.getFailedPasswordAttempts() >= MAX_PASSWORD_ATTEMPTS;
        if (exhausted) {
            verification.setTokenHash(null);
        }
        repository.saveAndFlush(verification);
        return new CommittingApiException(HttpStatus.BAD_REQUEST, "VERIFICATION_PASSWORD_INVALID", exhausted
                ? "Incorrect password. This link no longer works; send a new verification email from your Account page."
                : "Incorrect password.");
    }

    public void consume(EmailVerification verification) {
        repository.delete(verification);
        repository.flush();
    }

    private void sendLink(User user, EmailVerification verification, Instant now, String failureMessage) {
        String token = OpaqueToken.generate();
        LocalDate today = businessTime.today();
        verification.setTokenHash(OpaqueToken.hash(token));
        verification.setFailedPasswordAttempts(0);
        verification.setLastSentAt(now);
        if (today.equals(verification.getSendsDay())) {
            verification.setSendsToday(verification.getSendsToday() + 1);
        } else {
            verification.setSendsDay(today);
            verification.setSendsToday(1);
        }
        repository.saveAndFlush(verification);
        mailGateway.sendNow(verificationMail(user, token, verification.getExpiresAt()), failureMessage);
    }

    private OutgoingMail verificationMail(User user, String token, Instant expiresAt) {
        String link = mailProperties.trimmedPublicBaseUrl() + "/verify-email?token="
                + URLEncoder.encode(token, StandardCharsets.UTF_8);
        String expiry = EXPIRY_FORMAT.format(expiresAt);
        String text = "Hello " + user.getName() + ",\n\n"
                + "Please verify your email address for Onboarding Diary by opening this link while signed in:\n\n"
                + link + "\n\n"
                + "You'll be asked for your password. The link works until " + expiry + "; after that the account "
                + "is removed and you can sign up again.\n\n"
                + "If you didn't sign up, you can ignore this email.\n";
        String html = "<p>Hello " + HtmlUtils.htmlEscape(user.getName()) + ",</p>"
                + "<p>Please verify your email address for Onboarding Diary by opening this link while signed in:</p>"
                + "<p><a href=\"" + HtmlUtils.htmlEscape(link) + "\">Verify my email address</a></p>"
                + "<p>You'll be asked for your password. The link works until " + HtmlUtils.htmlEscape(expiry)
                + "; after that the account is removed and you can sign up again.</p>"
                + "<p>If you didn't sign up, you can ignore this email.</p>";
        return new OutgoingMail(user.getEmail(), "Verify your email address", text, html, "Verification email");
    }

    private BadRequestException linkInvalid() {
        return new BadRequestException("VERIFICATION_LINK_INVALID", LINK_INVALID_MESSAGE);
    }

    private static ApiException limited(String message) {
        return new ApiException(HttpStatus.TOO_MANY_REQUESTS, "VERIFICATION_RESEND_LIMITED", message);
    }
}
