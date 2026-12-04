package com.onboardingdiary.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.icegreen.greenmail.configuration.GreenMailConfiguration;
import com.icegreen.greenmail.util.GreenMail;
import com.icegreen.greenmail.util.ServerSetup;
import com.onboardingdiary.config.SecurityPolicyProperties;
import com.onboardingdiary.domain.AdminNotificationType;
import com.onboardingdiary.domain.User;
import com.onboardingdiary.domain.UserRole;
import com.onboardingdiary.repository.AdminNotificationRepository;
import com.onboardingdiary.repository.EmailVerificationRepository;
import com.onboardingdiary.repository.UserRepository;
import com.onboardingdiary.security.TotpCodeVerifier;
import com.onboardingdiary.service.ExpiredDataPurgeJob;
import com.onboardingdiary.service.SmtpHealthMonitor;
import jakarta.mail.BodyPart;
import jakarta.mail.Message;
import jakarta.mail.Multipart;
import jakarta.mail.internet.MimeMessage;
import java.io.IOException;
import java.net.ServerSocket;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Epic 12: email verification, password reset, temporary passwords and User Account Detail, against GreenMail. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AccountRecoveryIntegrationTest {

    private static final String PASSWORD = "Welcome1";
    private static final int PORT = freePort();
    private static final GreenMail GREEN_MAIL = new GreenMail(new ServerSetup(PORT, "127.0.0.1", ServerSetup.PROTOCOL_SMTP))
            .withConfiguration(GreenMailConfiguration.aConfig().withUser("mailer", "mail-secret"));
    private static final Pattern VERIFY_LINK = Pattern.compile("/verify-email\\?token=([A-Za-z0-9_-]+)");
    private static final Pattern RESET_LINK = Pattern.compile("/reset-password\\?token=([A-Za-z0-9_-]+)");

    static {
        GREEN_MAIL.start();
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        if (System.getenv("SPRING_DATASOURCE_URL") == null) {
            registry.add("spring.datasource.url",
                    () -> "jdbc:h2:mem:account-recovery-test;MODE=STRICT;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");
            registry.add("spring.datasource.driver-class-name", () -> "org.h2.Driver");
            registry.add("spring.datasource.username", () -> "sa");
            registry.add("spring.datasource.password", () -> "");
        }
        registry.add("app.mail.host", () -> "127.0.0.1");
        registry.add("app.mail.port", () -> PORT);
        registry.add("app.mail.security", () -> "NONE");
        registry.add("app.mail.username", () -> "mailer");
        registry.add("app.mail.password", () -> "mail-secret");
        registry.add("app.mail.from-address", () -> "noreply@onboardingdiary.local");
        registry.add("app.public-base-url", () -> "http://localhost:5173");
        registry.add("app.security.email-verification.enabled", () -> "true");
    }

    @AfterAll
    static void stopServer() {
        GREEN_MAIL.stop();
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private EmailVerificationRepository verificationRepository;
    @Autowired private AdminNotificationRepository notificationRepository;
    @Autowired private SecurityPolicyProperties policy;
    @Autowired private SmtpHealthMonitor healthMonitor;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private ExpiredDataPurgeJob purgeJob;
    @Autowired private TotpCodeVerifier verifier;

    @BeforeEach
    void reset() throws Exception {
        if (!GREEN_MAIL.isRunning()) {
            GREEN_MAIL.start();
        }
        GREEN_MAIL.purgeEmailFromAllMailboxes();
        healthMonitor.check();
    }

    @AfterEach
    void restore() {
        policy.getEmailVerification().setEnabled(true);
    }

    // ---------------------------------------------------------------- helpers

    private static String email(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
    }

    private ResultActions send(MockHttpServletRequestBuilder request, String token, Object body) throws Exception {
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body));
        }
        if (token != null) {
            request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        return mockMvc.perform(request);
    }

    private ResultActions postJson(String path, String token, Object body) throws Exception {
        return send(post(path), token, body);
    }

    private ResultActions getAs(String path, String token) throws Exception {
        return send(get(path), token, null);
    }

    private JsonNode json(ResultActions actions) throws Exception {
        return objectMapper.readTree(actions.andReturn().getResponse().getContentAsString());
    }

    private JsonNode signup(String email) throws Exception {
        return json(postJson("/api/auth/signup", null, Map.of("name", "Nadia Verify", "email", email, "password", PASSWORD))
                .andExpect(status().isCreated()));
    }

    private JsonNode login(String email, String password) throws Exception {
        return json(postJson("/api/auth/login", null, Map.of("email", email, "password", password))
                .andExpect(status().isOk()));
    }

    private User user(String email) {
        return userRepository.findByEmailIgnoreCase(email).orElseThrow();
    }

    /** Signs up and verifies, then gives the account {@code role}; returns a fresh session token. */
    private String activeAs(String email, UserRole role) throws Exception {
        String token = signup(email).get("token").asText();
        postJson("/api/account/verify-email", token, Map.of("token", latestToken(email, VERIFY_LINK), "password", PASSWORD))
                .andExpect(status().isOk());
        User user = user(email);
        user.setRole(role);
        userRepository.saveAndFlush(user);
        return login(email, PASSWORD).get("token").asText();
    }

    private List<MimeMessage> mailTo(String address) throws Exception {
        return Arrays.stream(GREEN_MAIL.getReceivedMessages())
                .filter(m -> {
                    try {
                        return Arrays.stream(m.getRecipients(Message.RecipientType.TO))
                                .anyMatch(a -> a.toString().contains(address));
                    } catch (Exception ex) {
                        throw new IllegalStateException(ex);
                    }
                })
                .toList();
    }

    private static String text(MimeMessage message) throws Exception {
        Object content = message.getContent();
        if (content instanceof String s) {
            return s;
        }
        return text((Multipart) content);
    }

    private static String text(Multipart multipart) throws Exception {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < multipart.getCount(); i++) {
            BodyPart part = multipart.getBodyPart(i);
            Object content = part.getContent();
            if (content instanceof Multipart nested) {
                out.append(text(nested));
            } else if (part.isMimeType("text/plain")) {
                out.append(content);
            }
        }
        return out.toString();
    }

    private String latestToken(String address, Pattern pattern) throws Exception {
        GREEN_MAIL.waitForIncomingEmail(5000, 1);
        List<MimeMessage> messages = mailTo(address);
        assertThat(messages).isNotEmpty();
        Matcher matcher = pattern.matcher(text(messages.get(messages.size() - 1)));
        assertThat(matcher.find()).as("link in email").isTrue();
        return matcher.group(1);
    }

    private void awaitMailCount(String address, int count) throws Exception {
        long deadline = System.currentTimeMillis() + 5000;
        while (mailTo(address).size() < count && System.currentTimeMillis() < deadline) {
            Thread.sleep(50);
        }
        assertThat(mailTo(address)).hasSize(count);
    }

    private void ageVerification(String email, Duration by) {
        String id = user(email).getId().toString();
        jdbcTemplate.update("update email_verifications set last_sent_at = ?, expires_at = ? where user_id = ?",
                Timestamp.from(Instant.now().minus(by)),
                Timestamp.from(verificationRepository.findByUserId(UUID.fromString(id)).orElseThrow()
                        .getExpiresAt().minus(by)), id);
    }

    // ---------------------------------------------------------------- email verification (US-40..US-46)

    @Test
    void signupStartsVerificationWithRestrictedAccess() throws Exception {
        String email = email("nadia");
        JsonNode response = signup(email);
        assertThat(response.get("status").asText()).isEqualTo("AUTHENTICATED");
        JsonNode profile = response.get("user");
        assertThat(profile.get("role").asText()).isEqualTo("EMAIL_VERIFICATION");
        Instant expiry = Instant.parse(profile.get("emailVerificationExpiresAt").asText());
        assertThat(Duration.between(Instant.now(), expiry)).isBetween(Duration.ofHours(23), Duration.ofHours(24));
        assertThat(profile.get("twoFactor").get("policy").asText()).isEqualTo("NOT_AVAILABLE");

        MimeMessage mail = mailTo(email).get(0);
        assertThat(mail.getSubject()).containsIgnoringCase("verify");
        assertThat(text(mail)).contains("http://localhost:5173/verify-email?token=").contains("Nadia Verify");

        String token = response.get("token").asText();
        getAs("/api/account/me", token).andExpect(status().isOk());
        send(patch("/api/account/me"), token, Map.of("name", "Nadia V", "version", 0)).andExpect(status().isOk());
        for (String path : List.of("/api/tasks", "/api/dashboard", "/api/account/totp", "/api/recruits")) {
            getAs(path, token).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("EMAIL_NOT_VERIFIED"));
        }
        postJson("/api/auth/logout", token, null).andExpect(status().isNoContent());
    }

    @Test
    void disabledVerificationKeepsV1Signup() throws Exception {
        policy.getEmailVerification().setEnabled(false);
        String email = email("plain");
        assertThat(signup(email).get("user").get("role").asText()).isEqualTo("PENDING");
        assertThat(mailTo(email)).isEmpty();
    }

    @Test
    void verificationNeedsOwnSessionLiveTokenAndPassword() throws Exception {
        String email = email("verify");
        String session = signup(email).get("token").asText();
        String link = latestToken(email, VERIFY_LINK);
        String otherSession = signup(email("other")).get("token").asText();

        postJson("/api/account/verify-email", otherSession, Map.of("token", link, "password", PASSWORD))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VERIFICATION_LINK_INVALID"));
        postJson("/api/account/verify-email", null, Map.of("token", link, "password", PASSWORD))
                .andExpect(status().isUnauthorized());
        postJson("/api/account/verify-email", session, Map.of("token", "not-a-real-token", "password", PASSWORD))
                .andExpect(jsonPath("$.error.code").value("VERIFICATION_LINK_INVALID"));
        postJson("/api/account/verify-email", session, Map.of("token", link, "password", "Wrong1234"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VERIFICATION_PASSWORD_INVALID"));

        JsonNode verified = json(postJson("/api/account/verify-email", session, Map.of("token", link, "password", PASSWORD))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store")));
        assertThat(verified.get("status").asText()).isEqualTo("AUTHENTICATED");
        assertThat(verified.get("user").get("role").asText()).isEqualTo("PENDING");
        assertThat(verified.get("user").hasNonNull("emailVerificationExpiresAt")).isFalse();
        getAs("/api/account/me", session).andExpect(status().isUnauthorized());
        getAs("/api/account/me", verified.get("token").asText()).andExpect(status().isOk());
        assertThat(user(email).getEmailVerifiedAt()).isNotNull();
        assertThat(verificationRepository.findByUserId(user(email).getId())).isEmpty();

        postJson("/api/account/verify-email", verified.get("token").asText(), Map.of("token", link, "password", PASSWORD))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("EMAIL_ALREADY_VERIFIED"));
    }

    @Test
    void fifthWrongPasswordInvalidatesLink() throws Exception {
        String email = email("wrongpw");
        String session = signup(email).get("token").asText();
        String link = latestToken(email, VERIFY_LINK);
        for (int i = 0; i < 5; i++) {
            postJson("/api/account/verify-email", session, Map.of("token", link, "password", "Wrong1234"))
                    .andExpect(jsonPath("$.error.code").value("VERIFICATION_PASSWORD_INVALID"));
        }
        postJson("/api/account/verify-email", session, Map.of("token", link, "password", PASSWORD))
                .andExpect(jsonPath("$.error.code").value("VERIFICATION_LINK_INVALID"));
    }

    @Test
    void resendIsLimitedSupersedesLinkAndKeepsDeadline() throws Exception {
        String email = email("resend");
        String session = signup(email).get("token").asText();
        String first = latestToken(email, VERIFY_LINK);
        Instant deadline = verificationRepository.findByUserId(user(email).getId()).orElseThrow().getExpiresAt();

        postJson("/api/account/resend-verification", session, null)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error.code").value("VERIFICATION_RESEND_LIMITED"));

        ageVerification(email, Duration.ofMinutes(2));
        Instant agedDeadline = deadline.minus(Duration.ofMinutes(2));
        postJson("/api/account/resend-verification", session, null).andExpect(status().isNoContent());
        awaitMailCount(email, 2);
        String second = latestToken(email, VERIFY_LINK);
        assertThat(second).isNotEqualTo(first);
        assertThat(verificationRepository.findByUserId(user(email).getId()).orElseThrow().getExpiresAt())
                .isEqualTo(agedDeadline);
        postJson("/api/account/verify-email", session, Map.of("token", first, "password", PASSWORD))
                .andExpect(jsonPath("$.error.code").value("VERIFICATION_LINK_INVALID"));

        jdbcTemplate.update("update email_verifications set sends_today = 5, last_sent_at = ? where user_id = ?",
                Timestamp.from(Instant.now().minus(Duration.ofMinutes(5))), user(email).getId().toString());
        postJson("/api/account/resend-verification", session, null)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error.message").value(org.hamcrest.Matchers.containsString("limit of 5")));

        postJson("/api/account/verify-email", session, Map.of("token", second, "password", PASSWORD))
                .andExpect(status().isOk());
    }

    @Test
    void expiredUnverifiedAccountCannotSignInCanBeReplacedAndIsPurged() throws Exception {
        String email = email("expired");
        String session = signup(email).get("token").asText();
        UUID firstId = user(email).getId();
        getAs("/api/account/me", session).andExpect(status().isOk());
        ageVerification(email, Duration.ofHours(25));
        getAs("/api/account/me", session).andExpect(status().isUnauthorized());

        postJson("/api/auth/login", null, Map.of("email", email, "password", PASSWORD))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("INVALID_CREDENTIALS"));
        signup(email);
        assertThat(user(email).getId()).isNotEqualTo(firstId);

        String purged = email("purged");
        signup(purged);
        ageVerification(purged, Duration.ofHours(25));
        purgeJob.run();
        assertThat(userRepository.findByEmailIgnoreCase(purged)).isEmpty();
        assertThat(userRepository.findByEmailIgnoreCase(email)).isPresent();
    }

    @Test
    void smtpFailureRollsBackSignupAndNotifiesAdmins() throws Exception {
        GREEN_MAIL.stop();
        String email = email("nomail");
        postJson("/api/auth/signup", null, Map.of("name", "No Mail", "email", email, "password", PASSWORD))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error.message").value(org.hamcrest.Matchers.containsString("was not created")));
        assertThat(userRepository.findByEmailIgnoreCase(email)).isEmpty();
        assertThat(notificationRepository.findAll())
                .anySatisfy(n -> {
                    assertThat(n.getType()).isIn(AdminNotificationType.EMAIL_DELIVERY_FAILURE,
                            AdminNotificationType.SMTP_CONNECTIVITY_FAILURE);
                    assertThat(n.getDescription()).doesNotContain("mail-secret").doesNotContain(PASSWORD);
                });

        String admin = activeAs(email("smtpadmin"), UserRole.ADMIN);
        assertThat(json(getAs("/api/dashboard", admin)).get("system").get("smtpWarning").isNull()).isTrue();
        healthMonitor.check();
        JsonNode warning = json(getAs("/api/dashboard", admin)).get("system").get("smtpWarning");
        assertThat(warning.hasNonNull("lastCheckedAt")).isTrue();
        assertThat(warning.get("reason").asText()).isNotBlank().doesNotContain("mail-secret");
    }

    @Test
    void adminHandlesUnverifiedAccounts() throws Exception {
        String admin = activeAs(email("admin"), UserRole.ADMIN);
        String email = email("unverified");
        signup(email);
        UUID id = user(email).getId();

        JsonNode list = json(getAs("/api/admin/users?role=EMAIL_VERIFICATION&q=" + email, admin).andExpect(status().isOk()));
        assertThat(list.get("content")).hasSize(1);
        assertThat(list.get("content").get(0).hasNonNull("verificationExpiresAt")).isTrue();
        assertThat(json(getAs("/api/dashboard", admin)).get("system").get("awaitingEmailVerification").asLong()).isPositive();

        send(patch("/api/admin/users/" + id), admin, Map.of("role", "RECRUIT", "version", user(email).getVersion()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("EMAIL_NOT_VERIFIED"));

        ageVerification(email, Duration.ofMinutes(2));
        postJson("/api/admin/users/" + id + "/resend-verification", admin, null).andExpect(status().isNoContent());
        awaitMailCount(email, 2);

        String verifiedEmail = email("verified");
        activeAs(verifiedEmail, UserRole.RECRUIT);
        UUID verified = user(verifiedEmail).getId();
        send(delete("/api/admin/users/" + verified), admin, null).andExpect(status().isConflict());
        send(delete("/api/admin/users/" + id), admin, null).andExpect(status().isNoContent());
        assertThat(userRepository.findById(id)).isEmpty();
        assertThat(verificationRepository.findByUserId(id)).isEmpty();
    }

    // ---------------------------------------------------------------- password reset (US-49, US-50)

    @Test
    void passwordResetIsEnumerationSafeSingleUseAndRevokesSessions() throws Exception {
        String email = email("reset");
        String session = activeAs(email, UserRole.RECRUIT);
        GREEN_MAIL.purgeEmailFromAllMailboxes();

        getAs("/api/auth/options", null).andExpect(jsonPath("$.passwordResetAvailable").value(true));
        String unknown = json(postJson("/api/auth/password-reset/request", null, Map.of("email", email("nobody")))
                .andExpect(status().isAccepted())).get("message").asText();
        String known = json(postJson("/api/auth/password-reset/request", null, Map.of("email", email.toUpperCase()))
                .andExpect(status().isAccepted())).get("message").asText();
        assertThat(known).isEqualTo(unknown);
        String token = latestToken(email, RESET_LINK);
        assertThat(GREEN_MAIL.getReceivedMessages()).hasSize(1);

        // Second request within a minute: same response, no email.
        postJson("/api/auth/password-reset/request", null, Map.of("email", email)).andExpect(status().isAccepted());
        Thread.sleep(200);
        assertThat(mailTo(email)).hasSize(1);

        getAs("/api/auth/password-reset/" + token, null)
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.valid").value(true))
                .andExpect(jsonPath("$.totpRequired").value(false));
        getAs("/api/auth/password-reset/bogus", null).andExpect(jsonPath("$.valid").value(false));

        postJson("/api/auth/password-reset/confirm", null, Map.of("token", token, "newPassword", "Brand-new2"))
                .andExpect(status().isNoContent());
        getAs("/api/account/me", session).andExpect(status().isUnauthorized());
        login(email, "Brand-new2");
        awaitMailCount(email, 2);
        assertThat(mailTo(email).get(1).getSubject()).containsIgnoringCase("password was changed");

        postJson("/api/auth/password-reset/confirm", null, Map.of("token", token, "newPassword", "Another3x"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("PASSWORD_RESET_LINK_INVALID"));
    }

    @Test
    void expiredResetLinkIsRejected() throws Exception {
        String email = email("stale");
        activeAs(email, UserRole.RECRUIT);
        GREEN_MAIL.purgeEmailFromAllMailboxes();
        postJson("/api/auth/password-reset/request", null, Map.of("email", email)).andExpect(status().isAccepted());
        String token = latestToken(email, RESET_LINK);
        jdbcTemplate.update("update password_reset_tokens set expires_at = ? where user_id = ?",
                Timestamp.from(Instant.now().minusSeconds(1)), user(email).getId().toString());
        getAs("/api/auth/password-reset/" + token, null).andExpect(jsonPath("$.valid").value(false));
        postJson("/api/auth/password-reset/confirm", null, Map.of("token", token, "newPassword", "Brand-new2"))
                .andExpect(jsonPath("$.error.code").value("PASSWORD_RESET_LINK_INVALID"));
    }

    @Test
    void unverifiedAccountsGetNoResetEmail() throws Exception {
        String email = email("noreset");
        signup(email);
        GREEN_MAIL.purgeEmailFromAllMailboxes();
        postJson("/api/auth/password-reset/request", null, Map.of("email", email)).andExpect(status().isAccepted());
        Thread.sleep(200);
        assertThat(mailTo(email)).isEmpty();
    }

    @Test
    void resetWithTotpRequiresCodeAndFifthWrongCodeInvalidatesLink() throws Exception {
        String email = email("totpreset");
        String session = activeAs(email, UserRole.RECRUIT);
        JsonNode setup = json(postJson("/api/account/totp/enrollment/start", session, Map.of()).andExpect(status().isOk()));
        String secret = setup.get("manualKey").asText();
        postJson("/api/account/totp/enrollment/confirm", session,
                Map.of("code", verifier.generate(secret, TotpCodeVerifier.stepAt(Instant.now()))))
                .andExpect(status().isOk());
        jdbcTemplate.update("update user_totp set last_used_step = 0 where user_id = ?", user(email).getId().toString());
        GREEN_MAIL.purgeEmailFromAllMailboxes();

        postJson("/api/auth/password-reset/request", null, Map.of("email", email)).andExpect(status().isAccepted());
        String token = latestToken(email, RESET_LINK);
        getAs("/api/auth/password-reset/" + token, null).andExpect(jsonPath("$.totpRequired").value(true));
        postJson("/api/auth/password-reset/confirm", null, Map.of("token", token, "newPassword", "Brand-new2"))
                .andExpect(jsonPath("$.error.code").value("VERIFICATION_REQUIRED"));

        String good = verifier.generate(secret, TotpCodeVerifier.stepAt(Instant.now()));
        String wrong = good.equals("000000") ? "111111" : "000000";
        for (int i = 0; i < 4; i++) {
            postJson("/api/auth/password-reset/confirm", null,
                    Map.of("token", token, "newPassword", "Brand-new2", "code", wrong))
                    .andExpect(jsonPath("$.error.code").value("VERIFICATION_FAILED"));
        }
        postJson("/api/auth/password-reset/confirm", null, Map.of("token", token, "newPassword", "Brand-new2", "code", wrong))
                .andExpect(jsonPath("$.error.code").value("PASSWORD_RESET_LINK_INVALID"));
        postJson("/api/auth/password-reset/confirm", null, Map.of("token", token, "newPassword", "Brand-new2", "code", good))
                .andExpect(jsonPath("$.error.code").value("PASSWORD_RESET_LINK_INVALID"));
    }

    // ---------------------------------------------------------------- temporary passwords (US-51, US-52)

    @Test
    void adminTemporaryPasswordForcesChangeBeforeAnySession() throws Exception {
        String adminEmail = email("tpadmin");
        String admin = activeAs(adminEmail, UserRole.ADMIN);
        String email = email("tptarget");
        String targetSession = activeAs(email, UserRole.RECRUIT);
        UUID target = user(email).getId();
        String path = "/api/admin/users/" + target + "/password";

        postJson(path, admin, Map.of("newPassword", "Temp-pass1", "password", "Wrong1234"))
                .andExpect(jsonPath("$.error.code").value("VERIFICATION_FAILED"));
        postJson("/api/admin/users/" + user(adminEmail).getId() + "/password", admin,
                Map.of("newPassword", "Temp-pass1", "password", PASSWORD))
                .andExpect(status().isConflict());
        postJson(path, admin, Map.of("newPassword", "short", "password", PASSWORD)).andExpect(status().isBadRequest());
        postJson(path, admin, Map.of("newPassword", "Temp-pass1", "password", PASSWORD)).andExpect(status().isNoContent());
        getAs("/api/account/me", targetSession).andExpect(status().isUnauthorized());

        JsonNode detail = json(getAs("/api/admin/users/" + target, admin));
        assertThat(detail.get("temporaryPasswordPending").asBoolean()).isTrue();
        assertThat(detail.hasNonNull("temporaryPasswordExpiresAt")).isTrue();

        JsonNode challenge = login(email, "Temp-pass1");
        assertThat(challenge.get("status").asText()).isEqualTo("PASSWORD_CHANGE_REQUIRED");
        assertThat(challenge.hasNonNull("token")).isFalse();
        String challengeToken = challenge.get("challengeToken").asText();
        postJson("/api/auth/login/password-change", null, Map.of("challengeToken", challengeToken, "newPassword", "Temp-pass1"))
                .andExpect(jsonPath("$.error.code").value("PASSWORD_REUSE_NOT_ALLOWED"));
        postJson("/api/auth/login/password-change", null,
                Map.of("challengeToken", challengeToken, "newPassword", "é".repeat(36) + "a1"))
                .andExpect(jsonPath("$.error.code").value("PASSWORD_TOO_LONG"));
        JsonNode done = json(postJson("/api/auth/login/password-change", null,
                Map.of("challengeToken", challengeToken, "newPassword", "Mine-now9"))
                .andExpect(status().isOk()));
        assertThat(done.get("status").asText()).isEqualTo("AUTHENTICATED");
        getAs("/api/account/me", done.get("token").asText()).andExpect(status().isOk());
        assertThat(user(email).isMustChangePassword()).isFalse();
        assertThat(login(email, "Mine-now9").get("status").asText()).isEqualTo("AUTHENTICATED");
    }

    @Test
    void expiredTemporaryPasswordAndUnverifiedTargetsAreRejected() throws Exception {
        String admin = activeAs(email("tpadmin2"), UserRole.ADMIN);
        String email = email("tpexpired");
        activeAs(email, UserRole.RECRUIT);
        postJson("/api/admin/users/" + user(email).getId() + "/password", admin,
                Map.of("newPassword", "Temp-pass1", "password", PASSWORD))
                .andExpect(status().isNoContent());
        jdbcTemplate.update("update users set temp_password_expires_at = ? where id = ?",
                Timestamp.from(Instant.now().minusSeconds(1)), user(email).getId().toString());
        postJson("/api/auth/login", null, Map.of("email", email, "password", "Temp-pass1"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("TEMPORARY_PASSWORD_EXPIRED"));

        String unverified = email("tpunverified");
        signup(unverified);
        postJson("/api/admin/users/" + user(unverified).getId() + "/password", admin,
                Map.of("newPassword", "Temp-pass1", "password", PASSWORD))
                .andExpect(status().isConflict());
    }

    // ---------------------------------------------------------------- User Account Detail (US-65)

    @Test
    void userAccountDetailShowsFactsWithoutSecrets() throws Exception {
        String admin = activeAs(email("detailadmin"), UserRole.ADMIN);
        String email = email("detail");
        activeAs(email, UserRole.RECRUIT);
        UUID id = user(email).getId();

        String body = getAs("/api/admin/users/" + id, admin)
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andReturn().getResponse().getContentAsString();
        JsonNode detail = objectMapper.readTree(body);
        assertThat(detail.get("user").get("email").asText()).isEqualTo(email);
        assertThat(detail.hasNonNull("lastLoginAt")).isTrue();
        assertThat(detail.hasNonNull("emailVerifiedAt")).isTrue();
        assertThat(detail.hasNonNull("passwordChangedAt")).isTrue();
        assertThat(detail.get("temporaryPasswordPending").asBoolean()).isFalse();
        assertThat(detail.get("twoFactor").get("enrolled").asBoolean()).isFalse();
        assertThat(body).doesNotContainIgnoringCase("hash").doesNotContainIgnoringCase("secret")
                .doesNotContain(user(email).getPasswordHash());

        getAs("/api/admin/users/" + UUID.randomUUID(), admin).andExpect(status().isNotFound());
        String recruit = login(email, PASSWORD).get("token").asText();
        getAs("/api/admin/users/" + id, recruit).andExpect(status().isForbidden());
    }

    private static int freePort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
