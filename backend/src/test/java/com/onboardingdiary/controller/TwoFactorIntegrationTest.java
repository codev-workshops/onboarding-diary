package com.onboardingdiary.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.onboardingdiary.config.SecurityPolicyProperties;
import com.onboardingdiary.config.TotpResetRunner;
import com.onboardingdiary.domain.TotpPolicy;
import com.onboardingdiary.domain.User;
import com.onboardingdiary.domain.UserRole;
import com.onboardingdiary.domain.UserTotp;
import com.onboardingdiary.repository.UserRecoveryCodeRepository;
import com.onboardingdiary.repository.UserRepository;
import com.onboardingdiary.repository.UserTotpRepository;
import com.onboardingdiary.security.SecretCipher;
import com.onboardingdiary.security.TotpCodeVerifier;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TwoFactorIntegrationTest {

    private static final String PASSWORD = "Welcome1";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private UserTotpRepository totpRepository;
    @Autowired private com.onboardingdiary.repository.MfaChallengeRepository challengeRepository;
    @Autowired private UserRecoveryCodeRepository recoveryCodeRepository;
    @Autowired private SecurityPolicyProperties policy;
    @Autowired private TotpCodeVerifier verifier;
    @Autowired private SecretCipher cipher;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private TotpResetRunner resetRunner;
    @Autowired private com.onboardingdiary.service.ExpiredDataPurgeJob purgeJob;
    @Autowired private PlatformTransactionManager transactionManager;

    @AfterEach
    void restorePolicy() {
        policy.getTotp().getPolicy().setAdmin(TotpPolicy.OPTIONAL);
        policy.getTotp().getPolicy().setManager(TotpPolicy.OPTIONAL);
        policy.getTotp().getPolicy().setRecruit(TotpPolicy.OPTIONAL);
        policy.getSignup().setNormalizedDomains(List.of());
        policy.getTotp().setResetEmail("");
    }

    // ---------------------------------------------------------------- helpers

    private String email(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
    }

    private ResultActions postJson(String path, String token, Object body) throws Exception {
        var request = post(path).contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body));
        if (token != null) {
            request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        return mockMvc.perform(request);
    }

    private JsonNode json(ResultActions actions) throws Exception {
        return objectMapper.readTree(actions.andReturn().getResponse().getContentAsString());
    }

    private JsonNode signup(String email) throws Exception {
        return json(postJson("/api/auth/signup", null, Map.of("name", "Two Factor", "email", email, "password", PASSWORD))
                .andExpect(status().isCreated()));
    }

    private JsonNode login(String email) throws Exception {
        return json(postJson("/api/auth/login", null, Map.of("email", email, "password", PASSWORD))
                .andExpect(status().isOk()));
    }

    private String signupAs(String email, UserRole role) throws Exception {
        signup(email);
        User user = userRepository.findByEmailIgnoreCase(email).orElseThrow();
        user.setRole(role);
        userRepository.saveAndFlush(user);
        return login(email).get("token").asText();
    }

    private String code(String secret, int offset) {
        return verifier.generate(secret, TotpCodeVerifier.stepAt(Instant.now()) + offset);
    }

    /** Lets the same real time step be used again so a test can perform several TOTP actions. */
    private void allowStepReuse(String email) {
        UUID userId = userRepository.findByEmailIgnoreCase(email).orElseThrow().getId();
        jdbcTemplate.update("update user_totp set last_used_step = 0 where user_id = ?", userId.toString());
    }

    private record Enrollment(String secret, String token, List<String> recoveryCodes) {
    }

    private Enrollment enroll(String token) throws Exception {
        JsonNode setup = json(postJson("/api/account/totp/enrollment/start", token, Map.of()).andExpect(status().isOk()));
        String secret = setup.get("manualKey").asText();
        assertThat(setup.get("otpauthUri").asText()).startsWith("otpauth://totp/Onboarding-Diary:").contains("secret=" + secret);
        long enrollStep = TotpCodeVerifier.stepAt(Instant.now());
        JsonNode done = json(postJson("/api/account/totp/enrollment/confirm", token,
                Map.of("code", verifier.generate(secret, enrollStep)))
                .andExpect(status().isOk()));
        List<String> codes = new ArrayList<>();
        done.get("recoveryCodes").forEach(n -> codes.add(n.asText()));
        return new Enrollment(secret, done.get("token").asText(), codes);
    }

    private JsonNode me(String token) throws Exception {
        return json(mockMvc.perform(get("/api/account/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk()));
    }

    private void expectRevoked(String token) throws Exception {
        mockMvc.perform(get("/api/account/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    private String verifyLogin(String email, Map<String, String> factor) throws Exception {
        JsonNode challenge = login(email);
        assertThat(challenge.get("status").asText()).isEqualTo("TOTP_REQUIRED");
        Map<String, String> body = new HashMap<>(factor);
        body.put("challengeToken", challenge.get("challengeToken").asText());
        return json(postJson("/api/auth/login/verify", null, body).andExpect(status().isOk())).get("token").asText();
    }

    // ---------------------------------------------------------------- allowed domains (US-29)

    @Test
    void allowedDomainsAreExactCaseInsensitiveSignupOnlyAndCheckedBeforeDuplicates() throws Exception {
        String existing = email("existing");
        signup(existing);
        policy.getSignup().setNormalizedDomains(List.of("acme.io"));

        postJson("/api/auth/signup", null, Map.of("name", "Sub", "email", "x-" + UUID.randomUUID() + "@sub.acme.io",
                "password", PASSWORD))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("EMAIL_DOMAIN_NOT_ALLOWED"))
                .andExpect(jsonPath("$.error.details[0].field").value("email"));
        postJson("/api/auth/signup", null, Map.of("name", "Dup", "email", existing, "password", PASSWORD))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("EMAIL_DOMAIN_NOT_ALLOWED"));

        JsonNode ok = signup(("ok-" + UUID.randomUUID().toString().substring(0, 8) + "@ACME.IO"));
        assertThat(ok.get("status").asText()).isEqualTo("AUTHENTICATED");
        assertThat(ok.get("token").asText()).isNotBlank();

        assertThat(login(existing).get("status").asText()).isEqualTo("AUTHENTICATED");
    }

    // ---------------------------------------------------------------- enrollment + login (US-31, US-33)

    @Test
    void optionalEnrollmentThenLoginRequiresSecondFactorWithSingleUseCodes() throws Exception {
        String email = email("enroll");
        String token = signup(email).get("token").asText();
        assertThat(me(token).get("twoFactor").get("policy").asText()).isEqualTo("OPTIONAL");
        assertThat(me(token).get("twoFactor").get("enrolled").asBoolean()).isFalse();

        postJson("/api/account/totp/enrollment/confirm", token, Map.of("code", "123456"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("TOTP_SETUP_EXPIRED"));
        JsonNode setup = json(postJson("/api/account/totp/enrollment/start", token, Map.of()).andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store")));
        String secret = setup.get("manualKey").asText();
        String stored = totpRepository.findByUserId(userRepository.findByEmailIgnoreCase(email).orElseThrow().getId())
                .orElseThrow().getPendingSecretEncrypted();
        assertThat(stored).doesNotContain(secret);
        assertThat(cipher.decrypt(stored)).isEqualTo(secret);
        postJson("/api/account/totp/enrollment/confirm", token, Map.of("code", code(secret, 5)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("VERIFICATION_FAILED"));
        long enrollStep = TotpCodeVerifier.stepAt(Instant.now());
        JsonNode done = json(postJson("/api/account/totp/enrollment/confirm", token,
                Map.of("code", verifier.generate(secret, enrollStep)))
                .andExpect(status().isOk()));
        assertThat(done.get("recoveryCodes")).hasSize(10);
        expectRevoked(token);
        String fresh = done.get("token").asText();
        JsonNode status = me(fresh).get("twoFactor");
        assertThat(status.get("enrolled").asBoolean()).isTrue();
        assertThat(status.get("recoveryCodesRemaining").asInt()).isEqualTo(10);
        assertThat(status.get("enrolledAt").asText()).isNotBlank();
        postJson("/api/account/totp/enrollment/start", fresh, Map.of())
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("TOTP_ALREADY_ENROLLED"));

        JsonNode challenge = login(email);
        assertThat(challenge.get("status").asText()).isEqualTo("TOTP_REQUIRED");
        assertThat(challenge.has("token")).isFalse();
        assertThat(challenge.get("challengeExpiresAt").asText()).isNotBlank();
        String challengeToken = challenge.get("challengeToken").asText();

        postJson("/api/auth/login/verify", null, Map.of("challengeToken", challengeToken))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("VERIFICATION_REQUIRED"));
        postJson("/api/auth/login/verify", null, Map.of("challengeToken", challengeToken, "code", "000000"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error.code").value("TOTP_CODE_INVALID"));
        String recovery = done.get("recoveryCodes").get(0).asText();
        JsonNode viaRecovery = json(postJson("/api/auth/login/verify", null,
                Map.of("challengeToken", challengeToken, "recoveryCode", recovery.toLowerCase()))
                .andExpect(status().isOk()));
        assertThat(viaRecovery.get("status").asText()).isEqualTo("AUTHENTICATED");
        assertThat(viaRecovery.get("recoveryCodesRemaining").asInt()).isEqualTo(9);
        me(viaRecovery.get("token").asText());

        // Challenge is single-use; recovery code is single-use.
        postJson("/api/auth/login/verify", null, Map.of("challengeToken", challengeToken, "code", code(secret, 1)))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error.code").value("MFA_CHALLENGE_INVALID"));
        String next = login(email).get("challengeToken").asText();
        postJson("/api/auth/login/verify", null, Map.of("challengeToken", next, "recoveryCode", recovery))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error.code").value("TOTP_CODE_INVALID"));

        // TOTP replay: the step used at enrollment and any accepted step cannot be used again.
        postJson("/api/auth/login/verify", null, Map.of("challengeToken", next, "code", verifier.generate(secret, enrollStep)))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error.code").value("TOTP_CODE_INVALID"));
        String later = verifier.generate(secret, Math.max(enrollStep, TotpCodeVerifier.stepAt(Instant.now())) + 1);
        postJson("/api/auth/login/verify", null, Map.of("challengeToken", next, "code", later))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("AUTHENTICATED"));
        String again = login(email).get("challengeToken").asText();
        postJson("/api/auth/login/verify", null, Map.of("challengeToken", again, "code", later))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error.code").value("TOTP_CODE_INVALID"));
    }

    @Test
    void challengeLocksAfterFiveWrongCodesAndExpiresAfterFiveMinutes() throws Exception {
        String email = email("lock");
        Enrollment enrollment = enroll(signup(email).get("token").asText());
        allowStepReuse(email);

        String challenge = login(email).get("challengeToken").asText();
        for (int i = 1; i <= 4; i++) {
            postJson("/api/auth/login/verify", null, Map.of("challengeToken", challenge, "code", "000000"))
                    .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error.code").value("TOTP_CODE_INVALID"));
        }
        postJson("/api/auth/login/verify", null, Map.of("challengeToken", challenge, "code", "000000"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error.code").value("MFA_CHALLENGE_INVALID"));
        postJson("/api/auth/login/verify", null, Map.of("challengeToken", challenge, "code", code(enrollment.secret(), 0)))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error.code").value("MFA_CHALLENGE_INVALID"));

        String expiring = login(email).get("challengeToken").asText();
        UUID userId = userRepository.findByEmailIgnoreCase(email).orElseThrow().getId();
        jdbcTemplate.update("update mfa_challenges set expires_at = ? where user_id = ? and consumed_at is null",
                java.sql.Timestamp.from(Instant.now().minusSeconds(1)), userId.toString());
        postJson("/api/auth/login/verify", null, Map.of("challengeToken", expiring, "code", code(enrollment.secret(), 0)))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error.code").value("MFA_CHALLENGE_INVALID"));
        postJson("/api/auth/login/verify", null, Map.of("challengeToken", "not-a-real-token", "code", "123456"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error.code").value("MFA_CHALLENGE_INVALID"));
    }

    @Test
    void outstandingChallengeDiesWhenSessionsAreRevoked() throws Exception {
        String email = email("cutoff");
        Enrollment enrollment = enroll(signup(email).get("token").asText());
        allowStepReuse(email);
        String challenge = login(email).get("challengeToken").asText();
        Thread.sleep(5);
        JsonNode changed = json(postJson("/api/account/change-password", enrollment.token(),
                Map.of("currentPassword", PASSWORD, "newPassword", PASSWORD,
                        "recoveryCode", enrollment.recoveryCodes().get(0))).andExpect(status().isOk()));
        assertThat(changed.get("token").asText()).isNotBlank();
        allowStepReuse(email);
        postJson("/api/auth/login/verify", null, Map.of("challengeToken", challenge, "code", code(enrollment.secret(), 0)))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error.code").value("MFA_CHALLENGE_INVALID"));
    }

    @Test
    void lockedChallengeCannotBeConsumedAndCounterIsNotOverwritten() throws Exception {
        String email = email("atomic");
        enroll(signup(email).get("token").asText());
        String challenge = login(email).get("challengeToken").asText();
        UUID userId = userRepository.findByEmailIgnoreCase(email).orElseThrow().getId();
        String id = jdbcTemplate.queryForObject(
                "select id from mfa_challenges where user_id = ? and consumed_at is null", String.class, userId.toString());
        for (int i = 0; i < 2; i++) {
            postJson("/api/auth/login/verify", null, Map.of("challengeToken", challenge, "code", "000000"))
                    .andExpect(status().isUnauthorized());
        }
        assertThat(jdbcTemplate.queryForObject("select failed_attempts from mfa_challenges where id = ?", Integer.class, id))
                .isEqualTo(2);
        jdbcTemplate.update("update mfa_challenges set failed_attempts = 5 where id = ?", id);
        Integer consumed = new org.springframework.transaction.support.TransactionTemplate(transactionManager)
                .execute(tx -> challengeRepository.consume(UUID.fromString(id), Instant.now(), 5));
        assertThat(consumed).isZero();
    }

    @Test
    void deviceChangeConfirmationGuessesCountTowardStepUpLimit() throws Exception {
        String email = email("devguess");
        Enrollment enrollment = enroll(signup(email).get("token").asText());
        String token = enrollment.token();
        postJson("/api/account/totp/device-change/start", token,
                Map.of("recoveryCode", enrollment.recoveryCodes().get(0))).andExpect(status().isOk());
        for (int i = 1; i <= 4; i++) {
            postJson("/api/account/totp/device-change/confirm", token, Map.of("code", "000000"))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("VERIFICATION_FAILED"));
        }
        postJson("/api/account/totp/device-change/confirm", token, Map.of("code", "000000"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error.code").value("SESSION_REVOKED"));
        expectRevoked(token);
    }

    // ---------------------------------------------------------------- policies (US-30, US-32)

    @Test
    void mandatoryPolicyForcesEnrollmentAtLoginWithoutIssuingJwt() throws Exception {
        String email = email("forced");
        signupAs(email, UserRole.RECRUIT);
        policy.getTotp().getPolicy().setRecruit(TotpPolicy.MANDATORY);

        JsonNode challenge = login(email);
        assertThat(challenge.get("status").asText()).isEqualTo("ENROLLMENT_REQUIRED");
        assertThat(challenge.has("token")).isFalse();
        String token = challenge.get("challengeToken").asText();

        postJson("/api/auth/login/verify", null, Map.of("challengeToken", token, "code", "123456"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error.code").value("MFA_CHALLENGE_INVALID"));
        postJson("/api/auth/login/enrollment/confirm", null, Map.of("challengeToken", token, "code", "123456"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("TOTP_SETUP_EXPIRED"));
        JsonNode setup = json(postJson("/api/auth/login/enrollment/start", null, Map.of("challengeToken", token))
                .andExpect(status().isOk()));
        String secret = setup.get("manualKey").asText();
        postJson("/api/auth/login/enrollment/confirm", null, Map.of("challengeToken", token, "code", code(secret, 5)))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error.code").value("TOTP_CODE_INVALID"));
        JsonNode done = json(postJson("/api/auth/login/enrollment/confirm", null,
                Map.of("challengeToken", token, "code", code(secret, 0))).andExpect(status().isOk()));
        assertThat(done.get("status").asText()).isEqualTo("AUTHENTICATED");
        assertThat(done.get("recoveryCodes")).hasSize(10);
        String fresh = done.get("token").asText();
        assertThat(me(fresh).get("twoFactor").get("policy").asText()).isEqualTo("MANDATORY");
        postJson("/api/auth/login/enrollment/confirm", null, Map.of("challengeToken", token, "code", code(secret, 1)))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error.code").value("MFA_CHALLENGE_INVALID"));

        postJson("/api/account/totp/unenroll", fresh, Map.of("code", code(secret, 1)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("TOTP_UNENROLL_NOT_ALLOWED"));
        assertThat(login(email).get("status").asText()).isEqualTo("TOTP_REQUIRED");
    }

    @Test
    void signupContinuesIntoForcedEnrollmentOnlyWhenAllRolesAreMandatory() throws Exception {
        policy.getTotp().getPolicy().setAdmin(TotpPolicy.MANDATORY);
        policy.getTotp().getPolicy().setManager(TotpPolicy.MANDATORY);
        JsonNode mixed = signup(email("mixed"));
        assertThat(mixed.get("status").asText()).isEqualTo("AUTHENTICATED");
        assertThat(me(mixed.get("token").asText()).get("twoFactor").get("policy").asText()).isEqualTo("NOT_AVAILABLE");

        policy.getTotp().getPolicy().setRecruit(TotpPolicy.MANDATORY);
        JsonNode forced = signup(email("allmand"));
        assertThat(forced.get("status").asText()).isEqualTo("ENROLLMENT_REQUIRED");
        assertThat(forced.has("token")).isFalse();
        assertThat(forced.get("challengeToken").asText()).isNotBlank();
    }

    @Test
    void notAvailablePolicyMakesEnrollmentDormantAndHidesEndpoints() throws Exception {
        String email = email("dormant");
        Enrollment enrollment = enroll(signupAs(email, UserRole.MANAGER));
        policy.getTotp().getPolicy().setManager(TotpPolicy.NOT_AVAILABLE);

        JsonNode plain = login(email);
        assertThat(plain.get("status").asText()).isEqualTo("AUTHENTICATED");
        String token = plain.get("token").asText();
        assertThat(me(token).get("twoFactor").get("policy").asText()).isEqualTo("NOT_AVAILABLE");
        postJson("/api/account/totp/enrollment/start", token, Map.of())
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("TOTP_NOT_AVAILABLE"));
        postJson("/api/account/totp/recovery-codes/regenerate", token, Map.of("recoveryCode", enrollment.recoveryCodes().get(0)))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("TOTP_NOT_AVAILABLE"));
        postJson("/api/account/change-password", token, Map.of("currentPassword", PASSWORD, "newPassword", PASSWORD))
                .andExpect(status().isOk());

        policy.getTotp().getPolicy().setManager(TotpPolicy.OPTIONAL);
        assertThat(login(email).get("status").asText()).isEqualTo("TOTP_REQUIRED");
    }

    // ---------------------------------------------------------------- step-up actions (US-34..US-37)

    @Test
    void changePasswordStepUpRevokesSessionsAfterFiveFailures() throws Exception {
        String email = email("stepup");
        Enrollment enrollment = enroll(signup(email).get("token").asText());
        String token = enrollment.token();
        Map<String, Object> base = Map.of("currentPassword", PASSWORD, "newPassword", "Welcome2");

        postJson("/api/account/change-password", token, base)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("VERIFICATION_REQUIRED"));
        Map<String, Object> wrong = new HashMap<>(base);
        wrong.put("code", "000000");
        for (int i = 1; i <= 4; i++) {
            postJson("/api/account/change-password", token, wrong)
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("VERIFICATION_FAILED"));
        }
        postJson("/api/account/change-password", token, wrong)
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error.code").value("SESSION_REVOKED"));
        expectRevoked(token);

        String relogged = verifyLogin(email, Map.of("recoveryCode", enrollment.recoveryCodes().get(0)));
        // Counter was reset by the revocation; a correct recovery code succeeds.
        Map<String, Object> good = new HashMap<>(base);
        good.put("recoveryCode", enrollment.recoveryCodes().get(1));
        JsonNode changed = json(postJson("/api/account/change-password", relogged, good).andExpect(status().isOk()));
        expectRevoked(relogged);
        me(changed.get("token").asText());
    }

    @Test
    void deviceChangeRegenerateAndUnenrollRequireVerificationAndRotateSessions() throws Exception {
        String email = email("device");
        Enrollment enrollment = enroll(signup(email).get("token").asText());
        String token = enrollment.token();

        postJson("/api/account/totp/device-change/start", token, Map.of())
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("VERIFICATION_REQUIRED"));
        JsonNode setup = json(postJson("/api/account/totp/device-change/start", token,
                Map.of("recoveryCode", enrollment.recoveryCodes().get(0))).andExpect(status().isOk()));
        String newSecret = setup.get("manualKey").asText();
        assertThat(newSecret).isNotEqualTo(enrollment.secret());
        postJson("/api/account/totp/device-change/confirm", token, Map.of("code", code(enrollment.secret(), 1)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("VERIFICATION_FAILED"));
        JsonNode changed = json(postJson("/api/account/totp/device-change/confirm", token,
                Map.of("code", code(newSecret, 0))).andExpect(status().isOk()));
        expectRevoked(token);
        token = changed.get("token").asText();
        allowStepReuse(email);

        String oldDevice = login(email).get("challengeToken").asText();
        postJson("/api/auth/login/verify", null, Map.of("challengeToken", oldDevice, "code", code(enrollment.secret(), 0)))
                .andExpect(status().isUnauthorized());

        JsonNode regenerated = json(postJson("/api/account/totp/recovery-codes/regenerate", token,
                Map.of("code", code(newSecret, 0))).andExpect(status().isOk()));
        assertThat(regenerated.get("recoveryCodes")).hasSize(10);
        assertThat(me(token).get("twoFactor").get("recoveryCodesRemaining").asInt()).isEqualTo(10);
        String fresh = login(email).get("challengeToken").asText();
        postJson("/api/auth/login/verify", null, Map.of("challengeToken", fresh, "recoveryCode", enrollment.recoveryCodes().get(1)))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error.code").value("TOTP_CODE_INVALID"));

        JsonNode off = json(postJson("/api/account/totp/unenroll", token,
                Map.of("recoveryCode", regenerated.get("recoveryCodes").get(0).asText())).andExpect(status().isOk()));
        expectRevoked(token);
        JsonNode status = me(off.get("token").asText()).get("twoFactor");
        assertThat(status.get("enrolled").asBoolean()).isFalse();
        assertThat(status.get("recoveryCodesRemaining").asInt()).isZero();
        assertThat(login(email).get("status").asText()).isEqualTo("AUTHENTICATED");
        UUID userId = userRepository.findByEmailIgnoreCase(email).orElseThrow().getId();
        assertThat(totpRepository.findByUserId(userId)).isEmpty();
        assertThat(recoveryCodeRepository.countByUserIdAndUsedAtIsNull(userId)).isZero();
    }

    @Test
    void expiredSetupCannotBeConfirmed() throws Exception {
        String email = email("expired");
        String token = signup(email).get("token").asText();
        String secret = json(postJson("/api/account/totp/enrollment/start", token, Map.of())).get("manualKey").asText();
        UUID userId = userRepository.findByEmailIgnoreCase(email).orElseThrow().getId();
        jdbcTemplate.update("update user_totp set pending_expires_at = ? where user_id = ?",
                java.sql.Timestamp.from(Instant.now().minusSeconds(1)), userId.toString());
        postJson("/api/account/totp/enrollment/confirm", token, Map.of("code", code(secret, 0)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("TOTP_SETUP_EXPIRED"));
    }

    // ---------------------------------------------------------------- Admin reset (US-38)

    @Test
    void adminResetRequiresReauthenticationAndRevokesTargetSessions() throws Exception {
        String adminToken = json(postJson("/api/auth/login", null,
                Map.of("email", "admin@onboardingdiary.local", "password", "Admin123!"))
                .andExpect(status().isOk())).get("token").asText();
        String targetEmail = email("target");
        Enrollment target = enroll(signupAs(targetEmail, UserRole.RECRUIT));
        UUID targetId = userRepository.findByEmailIgnoreCase(targetEmail).orElseThrow().getId();
        UUID adminId = userRepository.findByEmailIgnoreCase("admin@onboardingdiary.local").orElseThrow().getId();

        JsonNode list = json(mockMvc.perform(get("/api/admin/users").param("q", targetEmail)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)).andExpect(status().isOk()));
        assertThat(list.get("content").get(0).get("twoFactorEnrolled").asBoolean()).isTrue();

        postJson("/api/admin/users/" + targetId + "/totp/reset", target.token(), Map.of("password", PASSWORD))
                .andExpect(status().isForbidden());
        postJson("/api/admin/users/" + adminId + "/totp/reset", adminToken, Map.of("password", "Admin123!"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("TOTP_SELF_RESET_NOT_ALLOWED"));
        postJson("/api/admin/users/" + targetId + "/totp/reset", adminToken, Map.of())
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("VERIFICATION_REQUIRED"));
        postJson("/api/admin/users/" + targetId + "/totp/reset", adminToken, Map.of("password", "wrong-password"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("VERIFICATION_FAILED"));
        postJson("/api/admin/users/" + targetId + "/totp/reset", adminToken, Map.of("password", "Admin123!"))
                .andExpect(status().isNoContent());
        expectRevoked(target.token());
        assertThat(totpRepository.findByUserId(targetId)).isEmpty();
        assertThat(recoveryCodeRepository.countByUserIdAndUsedAtIsNull(targetId)).isZero();
        assertThat(login(targetEmail).get("status").asText()).isEqualTo("AUTHENTICATED");
        postJson("/api/admin/users/" + targetId + "/totp/reset", adminToken, Map.of("password", "Admin123!"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("TOTP_NOT_ENROLLED"));
    }

    @Test
    void enrolledAdminReauthenticatesWithOwnSecondFactor() throws Exception {
        String adminEmail = email("admin2");
        Enrollment admin = enroll(signupAs(adminEmail, UserRole.ADMIN));
        String targetEmail = email("target2");
        enroll(signupAs(targetEmail, UserRole.RECRUIT));
        UUID targetId = userRepository.findByEmailIgnoreCase(targetEmail).orElseThrow().getId();

        postJson("/api/admin/users/" + targetId + "/totp/reset", admin.token(), Map.of("password", PASSWORD))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("VERIFICATION_REQUIRED"));
        postJson("/api/admin/users/" + targetId + "/totp/reset", admin.token(),
                Map.of("recoveryCode", admin.recoveryCodes().get(0)))
                .andExpect(status().isNoContent());
    }

    // ---------------------------------------------------------------- emergency reset (US-39)

    @Test
    void emergencyResetRemovesEnrollmentRevokesSessionsAndIsIdempotent() throws Exception {
        String email = email("emergency");
        Enrollment enrollment = enroll(signup(email).get("token").asText());
        UUID userId = userRepository.findByEmailIgnoreCase(email).orElseThrow().getId();

        policy.getTotp().setResetEmail(email.toUpperCase());
        resetRunner.run(null);
        expectRevoked(enrollment.token());
        assertThat(totpRepository.findByUserId(userId)).isEmpty();
        assertThat(recoveryCodeRepository.countByUserIdAndUsedAtIsNull(userId)).isZero();
        String token = login(email).get("token").asText();

        resetRunner.run(null);
        me(token);

        policy.getTotp().setResetEmail("nobody-" + UUID.randomUUID() + "@example.com");
        resetRunner.run(null);
    }

    // ---------------------------------------------------------------- purge steps (Section 15.5)

    @Test
    void purgeJobRemovesExpiredChallengesAndUnfinishedSetups() throws Exception {
        String email = email("purge");
        String token = signup(email).get("token").asText();
        postJson("/api/account/totp/enrollment/start", token, Map.of()).andExpect(status().isOk());
        UUID userId = userRepository.findByEmailIgnoreCase(email).orElseThrow().getId();
        jdbcTemplate.update("update user_totp set pending_expires_at = ? where user_id = ?",
                java.sql.Timestamp.from(Instant.now().minusSeconds(60)), userId.toString());

        Map<String, Integer> counts = purgeJob.run();
        assertThat(counts.get("totpSetups")).isGreaterThanOrEqualTo(1);
        assertThat(totpRepository.findByUserId(userId)).isEmpty();
    }

    // ---------------------------------------------------------------- concurrency (Section 15.6)

    @Test
    void concurrentReplayAndRecoveryConsumptionHaveExactlyOneWinner() throws Exception {
        String email = email("race");
        enroll(signup(email).get("token").asText());
        UUID userId = userRepository.findByEmailIgnoreCase(email).orElseThrow().getId();
        UserTotp totp = totpRepository.findByUserId(userId).orElseThrow();
        long step = totp.getLastUsedStep() + 1;
        UUID codeId = recoveryCodeRepository.findByUserIdAndUsedAtIsNull(userId).get(0).getId();

        assertThat(race(() -> totpRepository.advanceLastUsedStep(totp.getId(), totp.getSecretEncrypted(), step)))
                .isEqualTo(1);
        assertThat(race(() -> recoveryCodeRepository.markUsed(codeId, Instant.now()))).isEqualTo(1);
    }

    @Test
    void replayGuardIgnoresReplacedSecretAndBumpsVersion() throws Exception {
        String email = email("guard");
        enroll(signup(email).get("token").asText());
        UUID userId = userRepository.findByEmailIgnoreCase(email).orElseThrow().getId();
        UserTotp totp = totpRepository.findByUserId(userId).orElseThrow();
        long step = totp.getLastUsedStep() + 1;

        assertThat(race(() -> totpRepository.advanceLastUsedStep(totp.getId(), "replaced-secret", step))).isZero();
        assertThat(race(() -> totpRepository.advanceLastUsedStep(totp.getId(), totp.getSecretEncrypted(), step)))
                .isEqualTo(1);
        assertThat(totpRepository.findByUserId(userId).orElseThrow().getVersion()).isGreaterThan(totp.getVersion());
    }

    private int race(Callable<Integer> update) throws Exception {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        int threads = 4;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Integer>> results = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                results.add(pool.submit(() -> {
                    start.await();
                    return tx.execute(s -> {
                        try {
                            return update.call();
                        } catch (Exception ex) {
                            throw new IllegalStateException(ex);
                        }
                    });
                }));
            }
            start.countDown();
            int winners = 0;
            for (Future<Integer> f : results) {
                winners += f.get();
            }
            return winners;
        } finally {
            pool.shutdownNow();
        }
    }
}
