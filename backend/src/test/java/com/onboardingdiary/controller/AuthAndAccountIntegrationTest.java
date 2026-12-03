package com.onboardingdiary.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.onboardingdiary.domain.AccountStatus;
import com.onboardingdiary.domain.User;
import com.onboardingdiary.repository.UserRepository;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthAndAccountIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    private String uniqueEmail(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
    }

    private JsonNode signupUser(String name, String email, String password) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", name,
                                "email", email,
                                "password", password
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString());
    }

    @Test
    void signupCreatesPendingAccountAndRejectsDuplicatesAndWeakPasswords() throws Exception {
        String email = uniqueEmail("signup");
        JsonNode created = signupUser("  Alex Rivera  ", email.toUpperCase(), "Welcome1");

        assertThat(created.get("token").asText()).isNotBlank();
        assertThat(created.get("user").get("email").asText()).isEqualTo(email.toLowerCase());
        assertThat(created.get("user").get("name").asText()).isEqualTo("Alex Rivera");
        assertThat(created.get("user").get("role").asText()).isEqualTo("PENDING");
        assertThat(created.get("user").get("accountStatus").asText()).isEqualTo("ACTIVE");

        // Duplicate email (case-insensitive) -> 409
        mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Another Alex",
                                "email", email,
                                "password", "Welcome1"
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("EMAIL_ALREADY_REGISTERED"));

        // Weak password (missing number) -> 400
        mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Weak Pass",
                                "email", uniqueEmail("weak"),
                                "password", "onlyletters"
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.error.details[0].field").value("password"));
    }

    @Test
    void loginLogoutAndRevokeSessionsEnforceImmediateInvalidation() throws Exception {
        String email = uniqueEmail("session");
        signupUser("Sam Chen", email, "Secret123");

        // Wrong password -> 401
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email,
                                "password", "Wrong999"
                        ))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("INVALID_CREDENTIALS"));

        // Valid login -> 200
        MvcResult loginRes = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email,
                                "password", "Secret123"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        String token1 = objectMapper.readTree(loginRes.getResponse().getContentAsString()).get("token").asText();

        // Works before logout
        mockMvc.perform(get("/api/account/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email));

        // Logout -> 204 and immediately revokes token1
        mockMvc.perform(post("/api/auth/logout")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token1))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/account/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token1))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("TOKEN_REVOKED"));

        // Login again and test /api/account/revoke-sessions
        MvcResult loginRes2 = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email,
                                "password", "Secret123"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        String token2 = objectMapper.readTree(loginRes2.getResponse().getContentAsString()).get("token").asText();

        mockMvc.perform(post("/api/account/revoke-sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token2))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/account/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token2))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("TOKEN_REVOKED"));
    }

    @Test
    void disabledUserCannotLoginOrUseExistingJwt() throws Exception {
        String email = uniqueEmail("disabled");
        JsonNode created = signupUser("Disabled User", email, "Password1");
        String token = created.get("token").asText();

        User user = userRepository.findByEmailIgnoreCase(email).orElseThrow();
        user.setAccountStatus(AccountStatus.DISABLED);
        userRepository.saveAndFlush(user);

        // Existing JWT rejected immediately
        mockMvc.perform(get("/api/account/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("ACCOUNT_DISABLED"));

        // Login rejected with 403
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email,
                                "password", "Password1"
                        ))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("ACCOUNT_DISABLED"));
    }

    @Test
    void pendingUserIsRestrictedToAccountAndUnauthenticatedGets401JsonEnvelope() throws Exception {
        // Unauthenticated protected endpoint -> 401 JSON envelope
        mockMvc.perform(get("/api/account/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));

        mockMvc.perform(get("/actuator/info"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));

        // Method not allowed on public OpenAPI route -> 405 with Allow header (not 500)
        mockMvc.perform(post("/v3/api-docs"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().exists("Allow"));

        String email = uniqueEmail("pending");
        String token = signupUser("Pending User", email, "Pending123").get("token").asText();

        mockMvc.perform(get("/api/account/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/tasks")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));

        mockMvc.perform(get("/api/admin/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    @Test
    void profileUpdateEnforcesOptimisticLockingAndChangePasswordRotatesToken() throws Exception {
        String email = uniqueEmail("profile");
        JsonNode created = signupUser("Priya Patel", email, "Initial123");
        String token = created.get("token").asText();
        long version = created.get("user").get("version").asLong();

        // Update profile succeeds and increments version
        mockMvc.perform(patch("/api/account/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Priya K. Patel",
                                "startDate", "2026-12-01",
                                "version", version
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Priya K. Patel"))
                .andExpect(jsonPath("$.startDate").value("2026-12-01"))
                .andExpect(jsonPath("$.version").value(version + 1));

        // Name-only PATCH preserves existing startDate
        mockMvc.perform(patch("/api/account/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Priya Patel Updated",
                                "version", version + 1
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Priya Patel Updated"))
                .andExpect(jsonPath("$.startDate").value("2026-12-01"))
                .andExpect(jsonPath("$.version").value(version + 2));

        // Explicit null startDate clears startDate
        mockMvc.perform(patch("/api/account/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Priya Patel Updated\",\"startDate\":null,\"version\":" + (version + 2) + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.startDate").isEmpty())
                .andExpect(jsonPath("$.version").value(version + 3));

        // Stale version -> 409 OPTIMISTIC_LOCK_CONFLICT
        mockMvc.perform(patch("/api/account/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Stale Name",
                                "version", version
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("OPTIMISTIC_LOCK_CONFLICT"));

        // Wrong current password -> 400
        mockMvc.perform(post("/api/account/change-password")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "currentPassword", "WrongPass1",
                                "newPassword", "NewPass456"
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_CURRENT_PASSWORD"));

        // Valid password change -> fresh token works, old token revoked
        MvcResult changeRes = mockMvc.perform(post("/api/account/change-password")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "currentPassword", "Initial123",
                                "newPassword", "NewPass456"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        String freshToken = objectMapper.readTree(changeRes.getResponse().getContentAsString()).get("token").asText();

        mockMvc.perform(get("/api/account/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("TOKEN_REVOKED"));

        mockMvc.perform(get("/api/account/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + freshToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Priya Patel Updated"));
    }
}
