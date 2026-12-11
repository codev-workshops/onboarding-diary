package com.codev.diary.users;

import static com.codev.diary.support.AuthTestSupport.ADMIN;
import static com.codev.diary.support.AuthTestSupport.DEV_PASSWORD;
import static com.codev.diary.support.AuthTestSupport.MANAGER;
import static com.codev.diary.support.AuthTestSupport.RECRUIT;
import static com.codev.diary.support.AuthTestSupport.accessToken;
import static com.codev.diary.support.AuthTestSupport.bearer;
import static com.codev.diary.support.AuthTestSupport.json;
import static com.codev.diary.support.AuthTestSupport.login;
import static com.codev.diary.support.AuthTestSupport.read;
import static com.codev.diary.support.AuthTestSupport.signup;
import static com.codev.diary.support.AuthTestSupport.uniqueEmail;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.codev.diary.auth.ResetTokenSender;
import com.codev.diary.security.JwtTokenService;
import com.codev.diary.security.Role;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;

@SpringBootTest
@AutoConfigureMockMvc
class UsersAuthApiTestSuite {

    private static final String TEMP_PASSWORD = "TempPass123";
    private static final String NEW_PASSWORD = "UpdatedPass456";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private ResetTokenSender resetTokenSender;

    private String adminToken;
    private String managerToken;
    private String recruitToken;
    private User adminUser;
    private User managerUser;
    private User recruitUser;
    private final Set<String> createdEmails = new HashSet<>();

    @BeforeEach
    void setUp() throws Exception {
        clearInvocations(resetTokenSender);
        createdEmails.clear();
        adminToken = accessToken(mockMvc, ADMIN);
        managerToken = accessToken(mockMvc, MANAGER);
        recruitToken = accessToken(mockMvc, RECRUIT);
        adminUser = userRepository.findByEmailIgnoreCase(ADMIN).orElseThrow();
        managerUser = userRepository.findByEmailIgnoreCase(MANAGER).orElseThrow();
        recruitUser = userRepository.findByEmailIgnoreCase(RECRUIT).orElseThrow();
    }

    @AfterEach
    void tearDown() {
        String nonSeeded = "SELECT id FROM users WHERE LOWER(email) NOT IN (?, ?, ?)";
        Object[] seeded = new Object[] {ADMIN, MANAGER, RECRUIT};
        jdbcTemplate.update("UPDATE users SET manager_id = NULL WHERE manager_id IN (" + nonSeeded + ")", seeded);
        jdbcTemplate.update("UPDATE users SET manager_id = NULL WHERE LOWER(email) NOT IN (?, ?, ?)", seeded);
        jdbcTemplate.update(
                "DELETE FROM issue_comments WHERE author_id IN ("
                        + nonSeeded
                        + ") OR issue_id IN (SELECT id FROM issues WHERE reporter_id IN ("
                        + nonSeeded
                        + "))",
                ADMIN,
                MANAGER,
                RECRUIT,
                ADMIN,
                MANAGER,
                RECRUIT);
        jdbcTemplate.update("UPDATE issues SET assignee_id = NULL WHERE assignee_id IN (" + nonSeeded + ")", seeded);
        jdbcTemplate.update("DELETE FROM issues WHERE reporter_id IN (" + nonSeeded + ")", seeded);
        jdbcTemplate.update(
                "DELETE FROM feedback WHERE author_id IN (" + nonSeeded + ") OR recipient_id IN (" + nonSeeded + ")",
                ADMIN,
                MANAGER,
                RECRUIT,
                ADMIN,
                MANAGER,
                RECRUIT);
        jdbcTemplate.update("DELETE FROM notes WHERE author_id IN (" + nonSeeded + ")", seeded);
        jdbcTemplate.update(
                "DELETE FROM tasks WHERE recruit_id IN (" + nonSeeded + ") OR created_by IN (" + nonSeeded + ")",
                ADMIN,
                MANAGER,
                RECRUIT,
                ADMIN,
                MANAGER,
                RECRUIT);
        jdbcTemplate.update("DELETE FROM password_reset_tokens WHERE user_id IN (" + nonSeeded + ")", seeded);
        jdbcTemplate.update("DELETE FROM refresh_tokens WHERE user_id IN (" + nonSeeded + ")", seeded);
        jdbcTemplate.update("DELETE FROM users WHERE LOWER(email) NOT IN (?, ?, ?)", seeded);
        createdEmails.clear();
    }

    private String newEmail() {
        String email = uniqueEmail();
        createdEmails.add(email);
        return email;
    }

    private static MockHttpServletRequestBuilder postJson(String url, Object body) {
        return post(url).contentType(MediaType.APPLICATION_JSON).content(json(body));
    }

    private static MockHttpServletRequestBuilder putJson(String url, Object body) {
        return put(url).contentType(MediaType.APPLICATION_JSON).content(json(body));
    }

    private static void assertNoPasswordHash(String responseBody) {
        assertThat(responseBody).doesNotContain("passwordHash").doesNotContain("password_hash");
    }

    private static String sha256(String token) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available", ex);
        }
    }

    private long createUserViaApi(String email, String fullName, Role role, Long managerId, String startDate)
            throws Exception {
        Map<String, Object> payload = new HashMap<>();
        payload.put("email", email);
        payload.put("fullName", fullName);
        payload.put("role", role.name());
        payload.put("temporaryPassword", TEMP_PASSWORD);
        if (managerId != null) {
            payload.put("managerId", managerId);
        }
        if (startDate != null) {
            payload.put("startDate", startDate);
        }
        String response = mockMvc.perform(
                        postJson("/api/v1/users", payload).header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertNoPasswordHash(response);
        return read(response).get("id").asLong();
    }

    private String requestResetToken(String email) throws Exception {
        mockMvc.perform(postJson("/api/v1/auth/password/forgot", Map.of("email", email.toUpperCase())))
                .andExpect(status().isAccepted())
                .andExpect(content().string(""));
        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        ArgumentCaptor<String> linkCaptor = ArgumentCaptor.forClass(String.class);
        verify(resetTokenSender, times(1)).send(userCaptor.capture(), linkCaptor.capture(), any());
        assertThat(userCaptor.getValue().getEmail()).isEqualTo(email);
        String link = linkCaptor.getValue();
        assertThat(link).contains("?token=");
        return link.substring(link.indexOf("token=") + "token=".length());
    }

    // -------------------------------------------------------------------------
    // Auth test cases (TC-AUTH-001 .. TC-AUTH-010)
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("TC-AUTH-001 Login returns JWT claims, refresh token, and profile for seeded accounts")
    void tcAuth001LoginSuccessAndJwtClaims() throws Exception {
        for (Map.Entry<String, String> account :
                Map.of(ADMIN, "ADMIN", MANAGER, "MANAGER", RECRUIT, "RECRUIT").entrySet()) {
            String email = account.getKey();
            String expectedRole = account.getValue();

            String body = mockMvc.perform(postJson(
                            "/api/v1/auth/login", Map.of("email", email.toUpperCase(), "password", DEV_PASSWORD)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.accessToken").isString())
                    .andExpect(jsonPath("$.refreshToken").isString())
                    .andExpect(jsonPath("$.tokenType").value("Bearer"))
                    .andExpect(jsonPath("$.expiresIn").value(3600))
                    .andExpect(jsonPath("$.user.email").value(email))
                    .andExpect(jsonPath("$.user.role").value(expectedRole))
                    .andExpect(jsonPath("$.user.active").value(true))
                    .andExpect(jsonPath("$.user.mustChangePassword").value(false))
                    .andExpect(jsonPath("$.user.passwordHash").doesNotExist())
                    .andReturn()
                    .getResponse()
                    .getContentAsString();
            assertNoPasswordHash(body);

            JsonNode parsed = read(body);
            Jwt decoded = jwtDecoder.decode(parsed.get("accessToken").asString());
            assertThat(decoded.getClaimAsString("iss")).isEqualTo(JwtTokenService.ISSUER);
            assertThat(decoded.getSubject()).isEqualTo(parsed.get("user").get("id").asString());
            assertThat(decoded.getClaimAsString(JwtTokenService.EMAIL_CLAIM)).isEqualTo(email);
            assertThat(decoded.getClaimAsString("role")).isEqualTo(expectedRole);
        }

        String meBody = mockMvc.perform(
                        get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(RECRUIT))
                .andExpect(jsonPath("$.managerId").value(managerUser.getId()))
                .andExpect(jsonPath("$.managerName").value(managerUser.getFullName()))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertNoPasswordHash(meBody);
    }

    @Test
    @DisplayName("TC-AUTH-002 Login rejects wrong password, unknown email, and inactive user with 401")
    void tcAuth002LoginFailuresAndInactiveUser401() throws Exception {
        String wrongPwBody = mockMvc.perform(
                        postJson("/api/v1/auth/login", Map.of("email", ADMIN, "password", "WrongPass999")))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andReturn()
                .getResponse()
                .getContentAsString();

        String unknownEmailBody = mockMvc.perform(
                        postJson("/api/v1/auth/login", Map.of("email", newEmail(), "password", DEV_PASSWORD)))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andReturn()
                .getResponse()
                .getContentAsString();

        String inactiveEmail = newEmail();
        JsonNode inactiveAuth = signup(mockMvc, inactiveEmail, DEV_PASSWORD);
        jdbcTemplate.update("UPDATE users SET active = FALSE WHERE email = ?", inactiveEmail);

        String inactiveBody = mockMvc.perform(
                        postJson("/api/v1/auth/login", Map.of("email", inactiveEmail, "password", DEV_PASSWORD)))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andReturn()
                .getResponse()
                .getContentAsString();

        // Identical error detail prevents user enumeration.
        String detail = read(wrongPwBody).get("detail").asString();
        assertThat(read(unknownEmailBody).get("detail").asString()).isEqualTo(detail);
        assertThat(read(inactiveBody).get("detail").asString()).isEqualTo(detail);

        // Inactive user's existing JWT and refresh token are also rejected with 401.
        mockMvc.perform(get("/api/v1/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, bearer(inactiveAuth.get("accessToken").asString())))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        mockMvc.perform(postJson(
                        "/api/v1/auth/refresh",
                        Map.of("refreshToken", inactiveAuth.get("refreshToken").asString())))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    @DisplayName("TC-AUTH-003 Signup creates active RECRUIT and rejects duplicate email with 409")
    void tcAuth003SignupCreatesRecruitAndRejectsDuplicate() throws Exception {
        String email = newEmail();
        String body = mockMvc.perform(postJson(
                        "/api/v1/auth/signup",
                        Map.of("email", email.toUpperCase(), "password", DEV_PASSWORD, "fullName", "  Jordan Recruit  ")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accessToken").isString())
                .andExpect(jsonPath("$.refreshToken").isString())
                .andExpect(jsonPath("$.user.email").value(email))
                .andExpect(jsonPath("$.user.fullName").value("Jordan Recruit"))
                .andExpect(jsonPath("$.user.role").value("RECRUIT"))
                .andExpect(jsonPath("$.user.active").value(true))
                .andExpect(jsonPath("$.user.mustChangePassword").value(false))
                .andExpect(jsonPath("$.user.managerId").doesNotExist())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertNoPasswordHash(body);

        // Signed-up account can immediately authenticate and call /me.
        JsonNode loggedIn = login(mockMvc, email, DEV_PASSWORD);
        mockMvc.perform(get("/api/v1/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, bearer(loggedIn.get("accessToken").asString())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email));

        // Duplicate email (different casing) -> 409 Conflict.
        mockMvc.perform(postJson(
                        "/api/v1/auth/signup",
                        Map.of("email", email.toUpperCase(), "password", DEV_PASSWORD, "fullName", "Duplicate")))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    @DisplayName("TC-AUTH-004 Password policy rejects weak and oversized passwords across auth flows")
    void tcAuth004PasswordPolicyEnforcement() throws Exception {
        String[] invalidPasswords = {
            "short1",
            "onlyletterslong",
            "1234567890123",
            "a1".repeat(37),
            "é".repeat(36) + "a1"
        };

        for (String bad : invalidPasswords) {
            mockMvc.perform(postJson(
                            "/api/v1/auth/signup",
                            Map.of("email", newEmail(), "password", bad, "fullName", "Policy Test")))
                    .andExpect(status().isBadRequest())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.errors[0].field").value("password"));
        }

        // Same policy applies to password/change and password/reset.
        for (String bad : new String[] {"weak1", "noDigitsHere", "é".repeat(36) + "a1"}) {
            mockMvc.perform(postJson(
                                    "/api/v1/auth/password/change",
                                    Map.of("currentPassword", DEV_PASSWORD, "newPassword", bad))
                            .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].field").value("newPassword"));

            mockMvc.perform(postJson("/api/v1/auth/password/reset", Map.of("token", "any-token", "newPassword", bad)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].field").value("newPassword"));
        }
    }

    @Test
    @DisplayName("TC-AUTH-005 Refresh rotates token and replay revokes entire session family")
    void tcAuth005RefreshRotationAndReplayRevocation() throws Exception {
        String email = newEmail();
        String token1 = signup(mockMvc, email, DEV_PASSWORD).get("refreshToken").asString();

        String refreshBody = mockMvc.perform(postJson("/api/v1/auth/refresh", Map.of("refreshToken", token1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isString())
                .andExpect(jsonPath("$.refreshToken").isString())
                .andExpect(jsonPath("$.user.email").value(email))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertNoPasswordHash(refreshBody);

        String token2 = read(refreshBody).get("refreshToken").asString();
        assertThat(token2).isNotEqualTo(token1);

        // Replaying rotated token1 fails with 401 and revokes token2 as well.
        mockMvc.perform(postJson("/api/v1/auth/refresh", Map.of("refreshToken", token1)))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        mockMvc.perform(postJson("/api/v1/auth/refresh", Map.of("refreshToken", token2)))
                .andExpect(status().isUnauthorized());

        // Unknown and expired refresh tokens are also rejected.
        mockMvc.perform(postJson("/api/v1/auth/refresh", Map.of("refreshToken", "unknown-refresh-token")))
                .andExpect(status().isUnauthorized());

        String freshToken = login(mockMvc, email, DEV_PASSWORD).get("refreshToken").asString();
        jdbcTemplate.update(
                "UPDATE refresh_tokens SET expires_at = ? WHERE token_hash = ?",
                Timestamp.from(Instant.now().minusSeconds(60)),
                sha256(freshToken));
        mockMvc.perform(postJson("/api/v1/auth/refresh", Map.of("refreshToken", freshToken)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("TC-AUTH-006 Logout revokes own refresh token and ignores foreign or missing tokens")
    void tcAuth006LogoutRevokesOwnRefreshToken() throws Exception {
        JsonNode userA = signup(mockMvc, newEmail(), DEV_PASSWORD);
        JsonNode userB = signup(mockMvc, newEmail(), DEV_PASSWORD);

        String accessA = userA.get("accessToken").asString();
        String refreshA = userA.get("refreshToken").asString();
        String refreshB = userB.get("refreshToken").asString();

        // Logout with no body succeeds.
        mockMvc.perform(post("/api/v1/auth/logout").header(HttpHeaders.AUTHORIZATION, bearer(accessA)))
                .andExpect(status().isNoContent());

        // Logout with another user's refresh token returns 204 without revoking user B's token.
        mockMvc.perform(postJson("/api/v1/auth/logout", Map.of("refreshToken", refreshB))
                        .header(HttpHeaders.AUTHORIZATION, bearer(accessA)))
                .andExpect(status().isNoContent());
        mockMvc.perform(postJson("/api/v1/auth/refresh", Map.of("refreshToken", refreshB)))
                .andExpect(status().isOk());

        // Logout with own refresh token revokes it.
        mockMvc.perform(postJson("/api/v1/auth/logout", Map.of("refreshToken", refreshA))
                        .header(HttpHeaders.AUTHORIZATION, bearer(accessA)))
                .andExpect(status().isNoContent());
        mockMvc.perform(postJson("/api/v1/auth/refresh", Map.of("refreshToken", refreshA)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("TC-AUTH-007 Admin-created user has mustChangePassword=true until password is changed")
    void tcAuth007MustChangePasswordFlagLifecycle() throws Exception {
        String email = newEmail();
        createUserViaApi(email, "First Login Recruit", Role.RECRUIT, managerUser.getId(), "2026-05-01");

        JsonNode firstLogin = login(mockMvc, email, TEMP_PASSWORD);
        assertThat(firstLogin.get("user").get("mustChangePassword").asBoolean()).isTrue();
        String access = firstLogin.get("accessToken").asString();

        mockMvc.perform(postJson(
                                "/api/v1/auth/password/change",
                                Map.of("currentPassword", TEMP_PASSWORD, "newPassword", NEW_PASSWORD))
                        .header(HttpHeaders.AUTHORIZATION, bearer(access)))
                .andExpect(status().isNoContent());

        // Flag is cleared on /me and subsequent login; old temporary password no longer works.
        mockMvc.perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, bearer(access)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mustChangePassword").value(false));

        mockMvc.perform(postJson("/api/v1/auth/login", Map.of("email", email, "password", TEMP_PASSWORD)))
                .andExpect(status().isUnauthorized());

        JsonNode secondLogin = login(mockMvc, email, NEW_PASSWORD);
        assertThat(secondLogin.get("user").get("mustChangePassword").asBoolean()).isFalse();
    }

    @Test
    @DisplayName("TC-AUTH-008 Password change rejects wrong current password and updateMe edits only fullName")
    void tcAuth008ChangePasswordWrongCurrentAndUpdateMe() throws Exception {
        String email = newEmail();
        String access = signup(mockMvc, email, DEV_PASSWORD).get("accessToken").asString();

        mockMvc.perform(postJson(
                                "/api/v1/auth/password/change",
                                Map.of("currentPassword", "WrongCurrent1", "newPassword", NEW_PASSWORD))
                        .header(HttpHeaders.AUTHORIZATION, bearer(access)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors[0].field").value("currentPassword"));

        // Original password still works.
        login(mockMvc, email, DEV_PASSWORD);

        // PUT /me updates only trimmed fullName and ignores email/role fields.
        String updated = mockMvc.perform(putJson(
                                "/api/v1/auth/me",
                                Map.of("fullName", "  Updated Profile  ", "email", "spoof@example.test", "role", "ADMIN"))
                        .header(HttpHeaders.AUTHORIZATION, bearer(access)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Updated Profile"))
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.role").value("RECRUIT"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertNoPasswordHash(updated);

        // Blank fullName is rejected with 400.
        mockMvc.perform(putJson("/api/v1/auth/me", Map.of("fullName", "   "))
                        .header(HttpHeaders.AUTHORIZATION, bearer(access)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("fullName"));
    }

    @Test
    @DisplayName("TC-AUTH-009 Forgot password always returns 202 and hashes stored reset tokens")
    void tcAuth009ForgotPasswordAlways202() throws Exception {
        // Unknown email -> 202, no token sent.
        mockMvc.perform(postJson("/api/v1/auth/password/forgot", Map.of("email", newEmail())))
                .andExpect(status().isAccepted())
                .andExpect(content().string(""));
        verify(resetTokenSender, never()).send(any(), any(), any());

        // Inactive user -> 202, no token sent.
        String inactiveEmail = newEmail();
        signup(mockMvc, inactiveEmail, DEV_PASSWORD);
        jdbcTemplate.update("UPDATE users SET active = FALSE WHERE email = ?", inactiveEmail);
        mockMvc.perform(postJson("/api/v1/auth/password/forgot", Map.of("email", inactiveEmail)))
                .andExpect(status().isAccepted())
                .andExpect(content().string(""));
        verify(resetTokenSender, never()).send(any(), any(), any());

        // Active user -> 202, token stored hashed (never plaintext), newer request invalidates older token.
        String activeEmail = newEmail();
        signup(mockMvc, activeEmail, DEV_PASSWORD);
        String firstToken = requestResetToken(activeEmail);
        List<String> storedHashes =
                jdbcTemplate.queryForList("SELECT token_hash FROM password_reset_tokens", String.class);
        assertThat(storedHashes).contains(sha256(firstToken)).doesNotContain(firstToken);

        clearInvocations(resetTokenSender);
        String secondToken = requestResetToken(activeEmail);

        mockMvc.perform(postJson(
                        "/api/v1/auth/password/reset", Map.of("token", firstToken, "newPassword", NEW_PASSWORD)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("token"));
        mockMvc.perform(postJson(
                        "/api/v1/auth/password/reset", Map.of("token", secondToken, "newPassword", NEW_PASSWORD)))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("TC-AUTH-010 Reset password works once, revokes sessions, and rejects expired or used tokens")
    void tcAuth010ResetPasswordValidExpiredAndUsed() throws Exception {
        String email = newEmail();
        createUserViaApi(email, "Reset Target", Role.RECRUIT, null, null);
        String existingRefresh = login(mockMvc, email, TEMP_PASSWORD).get("refreshToken").asString();

        // Valid reset clears mustChangePassword, revokes refresh tokens, and enables login with new password.
        String validToken = requestResetToken(email);
        mockMvc.perform(postJson(
                        "/api/v1/auth/password/reset", Map.of("token", validToken, "newPassword", NEW_PASSWORD)))
                .andExpect(status().isNoContent());

        JsonNode afterReset = login(mockMvc, email, NEW_PASSWORD);
        assertThat(afterReset.get("user").get("mustChangePassword").asBoolean()).isFalse();
        mockMvc.perform(postJson("/api/v1/auth/refresh", Map.of("refreshToken", existingRefresh)))
                .andExpect(status().isUnauthorized());

        // Reusing already-used token -> 400.
        mockMvc.perform(postJson(
                        "/api/v1/auth/password/reset", Map.of("token", validToken, "newPassword", "AnotherPass789")))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors[0].field").value("token"));

        // Expired token -> 400.
        clearInvocations(resetTokenSender);
        String expiredToken = requestResetToken(email);
        jdbcTemplate.update(
                "UPDATE password_reset_tokens SET expires_at = ? WHERE token_hash = ?",
                Timestamp.from(Instant.now().minusSeconds(10)),
                sha256(expiredToken));
        mockMvc.perform(postJson(
                        "/api/v1/auth/password/reset", Map.of("token", expiredToken, "newPassword", "AnotherPass789")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("token"));

        // Unknown token -> 400.
        mockMvc.perform(postJson(
                        "/api/v1/auth/password/reset", Map.of("token", "non-existent-token", "newPassword", "AnotherPass789")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("token"));
    }

    // -------------------------------------------------------------------------
    // Users test cases (TC-USR-001 .. TC-USR-010)
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("TC-USR-001 Admin creates user with profile fields and non-admins receive 403")
    void tcUsr001AdminCreateUserAndRbac() throws Exception {
        String email = newEmail();
        Map<String, Object> payload = Map.of(
                "email", email.toUpperCase(),
                "fullName", "  Avery Newhire  ",
                "role", "RECRUIT",
                "managerId", managerUser.getId(),
                "startDate", "2026-06-01",
                "temporaryPassword", TEMP_PASSWORD);

        // Manager and Recruit are forbidden from creating users.
        mockMvc.perform(postJson("/api/v1/users", payload).header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        mockMvc.perform(postJson("/api/v1/users", payload).header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isForbidden());

        // Admin creates the user.
        String body = mockMvc.perform(
                        postJson("/api/v1/users", payload).header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.fullName").value("Avery Newhire"))
                .andExpect(jsonPath("$.role").value("RECRUIT"))
                .andExpect(jsonPath("$.managerId").value(managerUser.getId()))
                .andExpect(jsonPath("$.managerName").value(managerUser.getFullName()))
                .andExpect(jsonPath("$.startDate").value("2026-06-01"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.mustChangePassword").value(true))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertNoPasswordHash(body);

        // Created user can log in with temporary password.
        login(mockMvc, email, TEMP_PASSWORD);
    }

    @Test
    @DisplayName("TC-USR-002 Admin create rejects duplicate email (409) and invalid managerId (400)")
    void tcUsr002AdminCreateDuplicateEmailAndInvalidManagerId() throws Exception {
        String existingEmail = newEmail();
        createUserViaApi(existingEmail, "Existing Recruit", Role.RECRUIT, null, null);

        // Duplicate email (case-insensitive) -> 409 Conflict.
        mockMvc.perform(postJson(
                                "/api/v1/users",
                                Map.of(
                                        "email", existingEmail.toUpperCase(),
                                        "fullName", "Duplicate",
                                        "role", "RECRUIT",
                                        "temporaryPassword", TEMP_PASSWORD))
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        // Non-existent managerId -> 400.
        mockMvc.perform(postJson(
                                "/api/v1/users",
                                Map.of(
                                        "email", newEmail(),
                                        "fullName", "Bad Manager Ref",
                                        "role", "RECRUIT",
                                        "managerId", 999999L,
                                        "temporaryPassword", TEMP_PASSWORD))
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("managerId"));

        // Non-MANAGER (ADMIN) as managerId -> 400.
        mockMvc.perform(postJson(
                                "/api/v1/users",
                                Map.of(
                                        "email", newEmail(),
                                        "fullName", "Admin As Manager",
                                        "role", "RECRUIT",
                                        "managerId", adminUser.getId(),
                                        "temporaryPassword", TEMP_PASSWORD))
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("managerId"));

        // Assigning managerId to a non-RECRUIT role -> 400.
        mockMvc.perform(postJson(
                                "/api/v1/users",
                                Map.of(
                                        "email", newEmail(),
                                        "fullName", "Manager With Manager",
                                        "role", "MANAGER",
                                        "managerId", managerUser.getId(),
                                        "temporaryPassword", TEMP_PASSWORD))
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("managerId"));

        // Inactive MANAGER as managerId -> 400.
        long inactiveMgrId = createUserViaApi(newEmail(), "Inactive Mgr", Role.MANAGER, null, null);
        mockMvc.perform(putJson("/api/v1/users/{id}/status", Map.of("active", false), inactiveMgrId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk());

        mockMvc.perform(postJson(
                                "/api/v1/users",
                                Map.of(
                                        "email", newEmail(),
                                        "fullName", "Assigned Inactive Mgr",
                                        "role", "RECRUIT",
                                        "managerId", inactiveMgrId,
                                        "temporaryPassword", TEMP_PASSWORD))
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("managerId"));
    }

    @Test
    @DisplayName("TC-USR-003 Admin list supports role, active, managerId, q filters and paging")
    void tcUsr003AdminListFiltersAndPaging() throws Exception {
        String tag = "FilterTarget" + System.nanoTime();
        String activeEmail = newEmail();
        String inactiveEmail = newEmail();
        createUserViaApi(activeEmail, tag + " Active", Role.RECRUIT, managerUser.getId(), "2026-06-10");
        long inactiveId = createUserViaApi(inactiveEmail, tag + " Inactive", Role.RECRUIT, managerUser.getId(), null);

        mockMvc.perform(putJson("/api/v1/users/{id}/status", Map.of("active", false), inactiveId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk());

        // Combined filters: role + active + managerId + q.
        String filtered = mockMvc.perform(get("/api/v1/users")
                        .param("role", "RECRUIT")
                        .param("active", "true")
                        .param("managerId", managerUser.getId().toString())
                        .param("q", tag.toLowerCase())
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].email").value(activeEmail))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertNoPasswordHash(filtered);

        // Filter active=false returns only the deactivated record.
        mockMvc.perform(get("/api/v1/users")
                        .param("active", "false")
                        .param("q", tag)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].email").value(inactiveEmail));

        // Wildcard characters in q are escaped safely.
        mockMvc.perform(get("/api/v1/users")
                        .param("q", "%_no_matching_user")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        // Paging with size=2 returns PageResponse metadata and distinct pages.
        String page0 = mockMvc.perform(get("/api/v1/users")
                        .param("page", "0")
                        .param("size", "2")
                        .param("sort", "id,asc")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andReturn()
                .getResponse()
                .getContentAsString();
        JsonNode page0Node = read(page0);
        assertThat(page0Node.get("totalElements").asLong()).isGreaterThanOrEqualTo(5);

        String page1 = mockMvc.perform(get("/api/v1/users")
                        .param("page", "1")
                        .param("size", "2")
                        .param("sort", "id,asc")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andReturn()
                .getResponse()
                .getContentAsString();
        JsonNode page1Node = read(page1);
        assertThat(page1Node.get("items").get(0).get("id").asLong())
                .isGreaterThan(page0Node.get("items").get(1).get("id").asLong());
    }

    @Test
    @DisplayName("TC-USR-004 Manager list and get are strictly scoped to own team")
    void tcUsr004ManagerTeamOnlyListAndScopedGet() throws Exception {
        long otherMgrId = createUserViaApi(newEmail(), "Other Manager", Role.MANAGER, null, null);
        long otherRecruitId = createUserViaApi(newEmail(), "Other Team Recruit", Role.RECRUIT, otherMgrId, null);
        long ownRecruitId = createUserViaApi(newEmail(), "Own Team Recruit", Role.RECRUIT, managerUser.getId(), null);

        // Manager list returns only recruits assigned to this manager.
        String listBody = mockMvc.perform(get("/api/v1/users")
                        .param("size", "100")
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertNoPasswordHash(listBody);
        JsonNode items = read(listBody).get("items");
        assertThat(items).isNotEmpty();
        for (JsonNode item : items) {
            assertThat(item.get("managerId").asLong()).isEqualTo(managerUser.getId());
            assertThat(item.get("id").asLong()).isNotEqualTo(otherRecruitId);
        }

        // Manager cannot escape scope by specifying another managerId query param.
        mockMvc.perform(get("/api/v1/users")
                        .param("managerId", String.valueOf(otherMgrId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        // Manager GET /{id}: 200 for self & own recruit, 404 for other team's recruit & admin.
        mockMvc.perform(get("/api/v1/users/{id}", managerUser.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/users/{id}", ownRecruitId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/users/{id}", otherRecruitId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        mockMvc.perform(get("/api/v1/users/{id}", adminUser.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("TC-USR-005 Recruit gets 403 on list and 404 on other users")
    void tcUsr005RecruitForbiddenOnListAnd404OnOtherUser() throws Exception {
        long peerRecruitId = createUserViaApi(newEmail(), "Peer Recruit", Role.RECRUIT, managerUser.getId(), null);

        // Recruit gets 403 on user list.
        mockMvc.perform(get("/api/v1/users").header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        // Recruit can read own profile (200), but gets 404 for peer, manager, and admin.
        mockMvc.perform(get("/api/v1/users/{id}", recruitUser.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(RECRUIT));
        mockMvc.perform(get("/api/v1/users/{id}", peerRecruitId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        mockMvc.perform(get("/api/v1/users/{id}", managerUser.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/users/{id}", adminUser.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("TC-USR-006 Updating role clears managerId and protects last active admin")
    void tcUsr006UpdateRoleClearsManagerId() throws Exception {
        // Promoting RECRUIT -> MANAGER clears their managerId.
        long recruitId = createUserViaApi(newEmail(), "Promoted Recruit", Role.RECRUIT, managerUser.getId(), null);
        String promotedEmail = newEmail();
        String promotedBody = mockMvc.perform(putJson(
                                "/api/v1/users/{id}",
                                Map.of(
                                        "email", promotedEmail,
                                        "fullName", "Now Manager",
                                        "role", "MANAGER",
                                        "startDate", "2026-07-01"),
                                recruitId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(promotedEmail))
                .andExpect(jsonPath("$.role").value("MANAGER"))
                .andExpect(jsonPath("$.managerId").doesNotExist())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertNoPasswordHash(promotedBody);

        // Demoting MANAGER -> RECRUIT clears managerId on recruits assigned to that manager.
        long subRecruitId = createUserViaApi(newEmail(), "Sub Recruit", Role.RECRUIT, recruitId, null);
        mockMvc.perform(putJson(
                                "/api/v1/users/{id}",
                                Map.of("email", promotedEmail, "fullName", "Back To Recruit", "role", "RECRUIT"),
                                recruitId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("RECRUIT"));

        mockMvc.perform(get("/api/v1/users/{id}", subRecruitId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.managerId").doesNotExist());

        // Duplicate email on update -> 409.
        mockMvc.perform(putJson(
                                "/api/v1/users/{id}",
                                Map.of("email", ADMIN, "fullName", "Dup", "role", "RECRUIT"),
                                recruitId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isConflict());

        // Cannot demote the last active ADMIN -> 400.
        mockMvc.perform(putJson(
                                "/api/v1/users/{id}",
                                Map.of("email", ADMIN, "fullName", "Ada Admin", "role", "MANAGER"),
                                adminUser.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("role"));
    }

    @Test
    @DisplayName("TC-USR-007 Admin assigns and unassigns manager with RECRUIT->MANAGER validation")
    void tcUsr007AssignAndUnassignManager() throws Exception {
        long recruitId = createUserViaApi(newEmail(), "Unassigned Recruit", Role.RECRUIT, null, null);

        // Non-admin -> 403.
        mockMvc.perform(putJson("/api/v1/users/{id}/manager", Map.of("managerId", managerUser.getId()), recruitId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isForbidden());

        // Assign active MANAGER -> 200.
        String assigned = mockMvc.perform(putJson(
                                "/api/v1/users/{id}/manager", Map.of("managerId", managerUser.getId()), recruitId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.managerId").value(managerUser.getId()))
                .andExpect(jsonPath("$.managerName").value(managerUser.getFullName()))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertNoPasswordHash(assigned);

        // Unassign manager (null) -> 200, managerId cleared.
        Map<String, Object> clearPayload = new HashMap<>();
        clearPayload.put("managerId", null);
        mockMvc.perform(putJson("/api/v1/users/{id}/manager", clearPayload, recruitId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.managerId").doesNotExist());

        // Assigning manager to non-RECRUIT -> 400.
        mockMvc.perform(putJson(
                                "/api/v1/users/{id}/manager", Map.of("managerId", managerUser.getId()), managerUser.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("managerId"));

        // Assigning non-MANAGER (ADMIN) -> 400.
        mockMvc.perform(putJson("/api/v1/users/{id}/manager", Map.of("managerId", adminUser.getId()), recruitId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("managerId"));
    }

    @Test
    @DisplayName("TC-USR-008 Deactivating user blocks existing JWT, refresh, and login; reactivating restores access")
    void tcUsr008DeactivateBlocksJwtAndLogin() throws Exception {
        String email = newEmail();
        long userId = createUserViaApi(email, "Deactivate Target", Role.RECRUIT, null, null);
        JsonNode session = login(mockMvc, email, TEMP_PASSWORD);
        String jwt = session.get("accessToken").asString();
        String refresh = session.get("refreshToken").asString();

        // Deactivate -> 200, active=false.
        String deactivated = mockMvc.perform(putJson("/api/v1/users/{id}/status", Map.of("active", false), userId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertNoPasswordHash(deactivated);

        // Existing JWT, refresh token, and fresh login all return 401.
        mockMvc.perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, bearer(jwt)))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        mockMvc.perform(postJson("/api/v1/auth/refresh", Map.of("refreshToken", refresh)))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(postJson("/api/v1/auth/login", Map.of("email", email, "password", TEMP_PASSWORD)))
                .andExpect(status().isUnauthorized());

        // Reactivate -> 200 and login works again.
        mockMvc.perform(putJson("/api/v1/users/{id}/status", Map.of("active", true), userId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true));
        login(mockMvc, email, TEMP_PASSWORD);

        // Deactivating a MANAGER clears managerId on their recruits.
        long tempMgrId = createUserViaApi(newEmail(), "Deactivating Mgr", Role.MANAGER, null, null);
        long assignedRecruitId = createUserViaApi(newEmail(), "Orphaned Recruit", Role.RECRUIT, tempMgrId, null);
        mockMvc.perform(putJson("/api/v1/users/{id}/status", Map.of("active", false), tempMgrId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/users/{id}", assignedRecruitId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.managerId").doesNotExist());
    }

    @Test
    @DisplayName("TC-USR-009 Admin self-deactivation is rejected with 400")
    void tcUsr009SelfDeactivationReturns400() throws Exception {
        mockMvc.perform(putJson("/api/v1/users/{id}/status", Map.of("active", false), adminUser.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors[0].field").value("active"));

        // Admin remains active and authenticated.
        mockMvc.perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true));
    }

    @Test
    @DisplayName("TC-USR-010 Admin-triggered password reset works and no auth/user JSON exposes passwordHash")
    void tcUsr010AdminTriggeredPasswordResetAndNoPasswordHashLeak() throws Exception {
        String email = newEmail();
        long userId = createUserViaApi(email, "Admin Reset Target", Role.RECRUIT, null, null);

        // Non-admin -> 403; unknown user -> 404.
        mockMvc.perform(post("/api/v1/users/{id}/password-reset", userId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/users/{id}/password-reset", 999999L)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isNotFound());

        // Admin triggers reset for active user -> 202 and sends usable reset token.
        mockMvc.perform(post("/api/v1/users/{id}/password-reset", userId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isAccepted())
                .andExpect(content().string(""));

        ArgumentCaptor<String> linkCaptor = ArgumentCaptor.forClass(String.class);
        verify(resetTokenSender, times(1)).send(any(User.class), linkCaptor.capture(), any());
        String link = linkCaptor.getValue();
        String token = link.substring(link.indexOf("token=") + "token=".length());

        mockMvc.perform(postJson("/api/v1/auth/password/reset", Map.of("token", token, "newPassword", NEW_PASSWORD)))
                .andExpect(status().isNoContent());

        // Login with new password succeeds and response never leaks passwordHash.
        String loginBody = mockMvc.perform(
                        postJson("/api/v1/auth/login", Map.of("email", email, "password", NEW_PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("passwordHash"))))
                .andExpect(content().string(not(containsString("password_hash"))))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertNoPasswordHash(loginBody);

        // Deactivated user cannot be issued a password reset -> 400, no link sent.
        clearInvocations(resetTokenSender);
        mockMvc.perform(putJson("/api/v1/users/{id}/status", Map.of("active", false), userId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/users/{id}/password-reset", userId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        verify(resetTokenSender, never()).send(any(), any(), any());
    }

    private static MockHttpServletRequestBuilder putJson(String urlTemplate, Object body, Object... uriVars) {
        return put(urlTemplate, uriVars).contentType(MediaType.APPLICATION_JSON).content(json(body));
    }
}

/** Package-private Surefire entry point so default {@code *Test} discovery runs {@link UsersAuthApiTestSuite}. */
class UsersAuthApiSuiteTest extends UsersAuthApiTestSuite {}
