package com.codev.diary.auth;

import static com.codev.diary.support.AuthTestSupport.ADMIN;
import static com.codev.diary.support.AuthTestSupport.DEV_PASSWORD;
import static com.codev.diary.support.AuthTestSupport.MANAGER;
import static com.codev.diary.support.AuthTestSupport.RECRUIT;
import static com.codev.diary.support.AuthTestSupport.accessToken;
import static com.codev.diary.support.AuthTestSupport.bearer;
import static com.codev.diary.support.AuthTestSupport.json;
import static com.codev.diary.support.AuthTestSupport.login;
import static com.codev.diary.support.AuthTestSupport.signup;
import static com.codev.diary.support.AuthTestSupport.uniqueEmail;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.codev.diary.security.JwtTokenService;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;

@SpringBootTest
@AutoConfigureMockMvc
class AuthControllerTest {

    private static final String NEW_PASSWORD = "Another456pass";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private JwtEncoder jwtEncoder;

    private static MockHttpServletRequestBuilder postJson(String url, Object body) {
        return post(url).contentType(MediaType.APPLICATION_JSON).content(json(body));
    }

    @ParameterizedTest
    @CsvSource({"admin@onboarding.local,ADMIN", "manager@onboarding.local,MANAGER", "recruit@onboarding.local,RECRUIT"})
    void seededAccountsCanLogIn(String email, String role) throws Exception {
        mockMvc.perform(postJson("/api/v1/auth/login", Map.of("email", email.toUpperCase(), "password", DEV_PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isString())
                .andExpect(jsonPath("$.refreshToken").isString())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(3600))
                .andExpect(jsonPath("$.user.email").value(email))
                .andExpect(jsonPath("$.user.role").value(role))
                .andExpect(jsonPath("$.user.mustChangePassword").value(false))
                .andExpect(jsonPath("$.user.passwordHash").doesNotExist());
    }

    @Test
    void recruitProfileIncludesManager() throws Exception {
        mockMvc.perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, bearer(accessToken(mockMvc, RECRUIT))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(RECRUIT))
                .andExpect(jsonPath("$.managerName").value("Morgan Manager"))
                .andExpect(jsonPath("$.startDate").isString())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void wrongPasswordIsRejected() throws Exception {
        mockMvc.perform(postJson("/api/v1/auth/login", Map.of("email", ADMIN, "password", "wrong-password1")))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value(AuthService.INVALID_CREDENTIALS))
                .andExpect(jsonPath("$.instance").value("/api/v1/auth/login"));
    }

    @Test
    void unknownEmailIsRejected() throws Exception {
        mockMvc.perform(postJson("/api/v1/auth/login", Map.of("email", uniqueEmail(), "password", DEV_PASSWORD)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value(AuthService.INVALID_CREDENTIALS));
    }

    @Test
    void inactiveUserCannotLogInRefreshOrUseToken() throws Exception {
        String email = uniqueEmail();
        JsonNode auth = signup(mockMvc, email, DEV_PASSWORD);
        deactivate(email);

        mockMvc.perform(postJson("/api/v1/auth/login", Map.of("email", email, "password", DEV_PASSWORD)))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(postJson("/api/v1/auth/refresh", Map.of("refreshToken", auth.get("refreshToken").asString())))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, bearer(auth.get("accessToken").asString())))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void loginValidatesInput() throws Exception {
        mockMvc.perform(postJson("/api/v1/auth/login", Map.of("email", "not-an-email", "password", "")))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Validation failed."))
                .andExpect(jsonPath("$.errors[*].field", hasItem("email")))
                .andExpect(jsonPath("$.errors[*].field", hasItem("password")));
    }

    @Test
    void malformedJsonIsBadRequest() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("{"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void signupCreatesActiveRecruit() throws Exception {
        String email = uniqueEmail();
        mockMvc.perform(postJson(
                        "/api/v1/auth/signup",
                        Map.of("email", email.toUpperCase(), "password", DEV_PASSWORD, "fullName", " New Hire ")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accessToken").isString())
                .andExpect(jsonPath("$.user.email").value(email))
                .andExpect(jsonPath("$.user.fullName").value("New Hire"))
                .andExpect(jsonPath("$.user.role").value("RECRUIT"))
                .andExpect(jsonPath("$.user.active").value(true))
                .andExpect(jsonPath("$.user.mustChangePassword").value(false))
                .andExpect(jsonPath("$.user.managerId").isEmpty());
        login(mockMvc, email, DEV_PASSWORD);
    }

    @Test
    void signupRejectsDuplicateEmail() throws Exception {
        mockMvc.perform(postJson(
                        "/api/v1/auth/signup",
                        Map.of("email", MANAGER.toUpperCase(), "password", DEV_PASSWORD, "fullName", "Copy")))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @ParameterizedTest
    @CsvSource({"short1", "onlyletterslong", "1234567890123"})
    void signupEnforcesPasswordPolicy(String password) throws Exception {
        mockMvc.perform(postJson(
                        "/api/v1/auth/signup", Map.of("email", uniqueEmail(), "password", password, "fullName", "Weak")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("password"));
    }

    @Test
    void refreshRotatesTokenAndDetectsReuse() throws Exception {
        String email = uniqueEmail();
        String first = signup(mockMvc, email, DEV_PASSWORD).get("refreshToken").asString();

        String body = mockMvc.perform(postJson("/api/v1/auth/refresh", Map.of("refreshToken", first)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.email").value(email))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String second = com.codev.diary.support.AuthTestSupport.read(body).get("refreshToken").asString();
        assertThat(second).isNotEqualTo(first);

        // Replaying the rotated token revokes the whole family, including the new token.
        mockMvc.perform(postJson("/api/v1/auth/refresh", Map.of("refreshToken", first)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value(AuthService.INVALID_REFRESH));
        mockMvc.perform(postJson("/api/v1/auth/refresh", Map.of("refreshToken", second)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void expiredRotatedTokenDoesNotRevokeNewerSessions() throws Exception {
        String email = uniqueEmail();
        String first = signup(mockMvc, email, DEV_PASSWORD).get("refreshToken").asString();
        String second = com.codev.diary.support.AuthTestSupport.read(mockMvc.perform(
                                postJson("/api/v1/auth/refresh", Map.of("refreshToken", first)))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString())
                .get("refreshToken")
                .asString();
        jdbcTemplate.update(
                "UPDATE refresh_tokens SET expires_at = ? WHERE token_hash = ?",
                java.sql.Timestamp.from(Instant.now().minusSeconds(60)),
                TokenHashing.sha256(first));

        mockMvc.perform(postJson("/api/v1/auth/refresh", Map.of("refreshToken", first)))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(postJson("/api/v1/auth/refresh", Map.of("refreshToken", second)))
                .andExpect(status().isOk());
    }

    @Test
    void passwordsBeyondBcryptLimitAreRejectedAsValidationErrors() throws Exception {
        String tooManyChars = "a1".repeat(37);
        String tooManyBytes = "é".repeat(36) + "a1";
        for (String password : new String[] {tooManyChars, tooManyBytes}) {
            mockMvc.perform(postJson(
                            "/api/v1/auth/signup",
                            Map.of("email", uniqueEmail(), "password", password, "fullName", "Long")))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].field").value("password"));
        }
        String token = accessToken(mockMvc, RECRUIT);
        mockMvc.perform(postJson(
                                "/api/v1/auth/password/change",
                                Map.of("currentPassword", DEV_PASSWORD, "newPassword", tooManyBytes))
                        .header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("newPassword"));
        mockMvc.perform(postJson("/api/v1/auth/password/reset", Map.of("token", "abc", "newPassword", tooManyBytes)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("newPassword"));
    }

    @Test
    void refreshRejectsUnknownAndExpiredTokens() throws Exception {
        mockMvc.perform(postJson("/api/v1/auth/refresh", Map.of("refreshToken", "not-a-real-token")))
                .andExpect(status().isUnauthorized());

        String email = uniqueEmail();
        String token = signup(mockMvc, email, DEV_PASSWORD).get("refreshToken").asString();
        jdbcTemplate.update(
                "UPDATE refresh_tokens SET expires_at = ? WHERE user_id = (SELECT id FROM users WHERE email = ?)",
                java.sql.Timestamp.from(Instant.now().minusSeconds(60)),
                email);
        mockMvc.perform(postJson("/api/v1/auth/refresh", Map.of("refreshToken", token)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void refreshValidatesInput() throws Exception {
        mockMvc.perform(postJson("/api/v1/auth/refresh", Map.of())).andExpect(status().isBadRequest());
    }

    @Test
    void logoutRevokesRefreshToken() throws Exception {
        JsonNode auth = signup(mockMvc, uniqueEmail(), DEV_PASSWORD);
        String refresh = auth.get("refreshToken").asString();
        String access = auth.get("accessToken").asString();

        mockMvc.perform(postJson("/api/v1/auth/logout", Map.of("refreshToken", refresh))
                        .header(HttpHeaders.AUTHORIZATION, bearer(access)))
                .andExpect(status().isNoContent());
        mockMvc.perform(postJson("/api/v1/auth/refresh", Map.of("refreshToken", refresh)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void logoutWithoutBodyOrWithForeignTokenSucceedsWithoutRevoking() throws Exception {
        JsonNode other = signup(mockMvc, uniqueEmail(), DEV_PASSWORD);
        String access = accessToken(mockMvc, RECRUIT);

        mockMvc.perform(post("/api/v1/auth/logout").header(HttpHeaders.AUTHORIZATION, bearer(access)))
                .andExpect(status().isNoContent());
        mockMvc.perform(postJson("/api/v1/auth/logout", Map.of("refreshToken", ""))
                        .header(HttpHeaders.AUTHORIZATION, bearer(access)))
                .andExpect(status().isNoContent());
        mockMvc.perform(postJson("/api/v1/auth/logout", Map.of("refreshToken", other.get("refreshToken").asString()))
                        .header(HttpHeaders.AUTHORIZATION, bearer(access)))
                .andExpect(status().isNoContent());
        mockMvc.perform(postJson("/api/v1/auth/refresh", Map.of("refreshToken", other.get("refreshToken").asString())))
                .andExpect(status().isOk());
    }

    @Test
    void protectedEndpointsRequireToken() throws Exception {
        mockMvc.perform(post("/api/v1/auth/logout")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        mockMvc.perform(put("/api/v1/auth/me").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(postJson("/api/v1/auth/password/change", Map.of())).andExpect(status().isUnauthorized());
    }

    @Test
    void tamperedTokenIsRejected() throws Exception {
        String token = accessToken(mockMvc, ADMIN);
        String tampered = token.substring(0, token.length() - 4) + (token.endsWith("AAAA") ? "BBBB" : "AAAA");
        mockMvc.perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, bearer(tampered)))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void expiredTokenIsRejected() throws Exception {
        Instant past = Instant.now().minusSeconds(3600);
        String token = encode(JwtClaimsSet.builder()
                .issuer(JwtTokenService.ISSUER)
                .subject("1")
                .issuedAt(past.minusSeconds(60))
                .expiresAt(past)
                .build());
        mockMvc.perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tokenWhoseEmailNoLongerMatchesTheUserIsRejected() throws Exception {
        String token = encode(JwtClaimsSet.builder()
                .subject(jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", String.class, ADMIN))
                .claim(JwtTokenService.EMAIL_CLAIM, "someone-else@example.test")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60))
                .build());
        mockMvc.perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tokenForUnknownOrMalformedSubjectIsRejected() throws Exception {
        for (String subject : new String[] {"999999", "not-a-number"}) {
            String token = encode(JwtClaimsSet.builder()
                    .subject(subject)
                    .issuedAt(Instant.now())
                    .expiresAt(Instant.now().plusSeconds(60))
                    .build());
            mockMvc.perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                    .andExpect(status().isUnauthorized());
        }
    }

    @Test
    @WithMockUser(roles = "GUEST")
    void unknownRoleIsForbidden() throws Exception {
        mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void updateMeChangesOnlyFullName() throws Exception {
        String email = uniqueEmail();
        String access = signup(mockMvc, email, DEV_PASSWORD).get("accessToken").asString();

        mockMvc.perform(put("/api/v1/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, bearer(access))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("fullName", "  Renamed Person ", "email", "hacker@example.test"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Renamed Person"))
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.role").value("RECRUIT"));

        mockMvc.perform(put("/api/v1/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, bearer(access))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("fullName", " "))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("fullName"));
    }

    @Test
    void changePasswordRequiresCurrentPassword() throws Exception {
        String email = uniqueEmail();
        String access = signup(mockMvc, email, DEV_PASSWORD).get("accessToken").asString();

        mockMvc.perform(postJson(
                                "/api/v1/auth/password/change",
                                Map.of("currentPassword", "wrong-password1", "newPassword", NEW_PASSWORD))
                        .header(HttpHeaders.AUTHORIZATION, bearer(access)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("currentPassword"));

        mockMvc.perform(postJson(
                                "/api/v1/auth/password/change",
                                Map.of("currentPassword", DEV_PASSWORD, "newPassword", "weak"))
                        .header(HttpHeaders.AUTHORIZATION, bearer(access)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("newPassword"));

        mockMvc.perform(postJson(
                                "/api/v1/auth/password/change",
                                Map.of("currentPassword", DEV_PASSWORD, "newPassword", NEW_PASSWORD))
                        .header(HttpHeaders.AUTHORIZATION, bearer(access)))
                .andExpect(status().isNoContent());

        mockMvc.perform(postJson("/api/v1/auth/login", Map.of("email", email, "password", DEV_PASSWORD)))
                .andExpect(status().isUnauthorized());
        login(mockMvc, email, NEW_PASSWORD);
    }

    private String encode(JwtClaimsSet claims) {
        return jwtEncoder
                .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }

    private void deactivate(String email) {
        jdbcTemplate.update("UPDATE users SET active = FALSE WHERE email = ?", email);
    }
}
