package com.codev.diary.security;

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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.codev.diary.auth.ResetTokenSender;
import com.codev.diary.users.User;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.yaml.snakeyaml.Yaml;
import tools.jackson.databind.JsonNode;

/**
 * Security test matrix covering TC-SEC-101 through TC-SEC-110 from {@code docs/test-plan.md}.
 */
@SpringBootTest
@AutoConfigureMockMvc
class SecurityMatrixTest {

    private static final Path OPENAPI_CONTRACT = Path.of("..", "docs", "openapi.yaml");
    private static final Set<String> HTTP_METHODS = Set.of("get", "post", "put", "patch", "delete");
    private static final Set<String> PUBLIC_V1_OPERATIONS = Set.of(
            "POST /api/v1/auth/login",
            "POST /api/v1/auth/signup",
            "POST /api/v1/auth/refresh",
            "POST /api/v1/auth/password/forgot",
            "POST /api/v1/auth/password/reset");

    private static final String XSS_PAYLOAD = "<script>alert(1)</script>";
    private static final String SQLI_PAYLOAD = "' OR 1=1 --";
    private static final String NEW_PASSWORD = "Reset-Pass-99!";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtEncoder jwtEncoder;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private ResetTokenSender resetTokenSender;

    @BeforeEach
    void resetMocks() {
        clearInvocations(resetTokenSender);
    }

    @AfterEach
    void cleanUpTestData() {
        jdbcTemplate.update("DELETE FROM issue_comments");
        jdbcTemplate.update("DELETE FROM notes");
        jdbcTemplate.update("DELETE FROM feedback");
        jdbcTemplate.update("DELETE FROM issues");
        jdbcTemplate.update("DELETE FROM tasks");
        jdbcTemplate.update(
                "DELETE FROM password_reset_tokens WHERE user_id IN (SELECT id FROM users WHERE email NOT IN (?, ?, ?))",
                ADMIN,
                MANAGER,
                RECRUIT);
        jdbcTemplate.update(
                "DELETE FROM refresh_tokens WHERE user_id IN (SELECT id FROM users WHERE email NOT IN (?, ?, ?))",
                ADMIN,
                MANAGER,
                RECRUIT);
        jdbcTemplate.update(
                "UPDATE users SET manager_id = NULL WHERE email NOT IN (?, ?, ?)", ADMIN, MANAGER, RECRUIT);
        jdbcTemplate.update("DELETE FROM users WHERE email NOT IN (?, ?, ?)", ADMIN, MANAGER, RECRUIT);
    }

    @Test
    @DisplayName("TC-SEC-101: every non-public /api/v1 endpoint in openapi.yaml rejects unauthenticated calls with 401")
    @SuppressWarnings("unchecked")
    void tcSec101EveryProtectedApiV1EndpointRejectsAnonymousRequests() throws Exception {
        Map<String, Object> spec = readOpenApiSpec();
        Map<String, Map<String, Object>> paths = (Map<String, Map<String, Object>>) spec.get("paths");
        assertThat(paths).isNotNull();

        Set<String> declaredPublicV1 = new TreeSet<>();
        int protectedChecked = 0;

        for (Map.Entry<String, Map<String, Object>> pathEntry : paths.entrySet()) {
            String path = pathEntry.getKey();
            if (!path.startsWith("/api/v1")) {
                continue;
            }
            String concretePath = path.replaceAll("\\{[^}]+}", "1");
            for (Map.Entry<String, Object> methodEntry : pathEntry.getValue().entrySet()) {
                String method = methodEntry.getKey().toLowerCase();
                if (!HTTP_METHODS.contains(method)) {
                    continue;
                }
                String opKey = method.toUpperCase() + " " + path;
                Map<String, Object> operation = (Map<String, Object>) methodEntry.getValue();
                Object security = operation.get("security");
                if (security instanceof List<?> list && list.isEmpty()) {
                    declaredPublicV1.add(opKey);
                    continue;
                }
                assertThat(PUBLIC_V1_OPERATIONS)
                        .as("Protected operation %s must not be in public allowlist", opKey)
                        .doesNotContain(opKey);

                MockHttpServletRequestBuilder req =
                        MockMvcRequestBuilders.request(HttpMethod.valueOf(method.toUpperCase()), concretePath);
                if (method.equals("post") || method.equals("put") || method.equals("patch")) {
                    req.contentType(MediaType.APPLICATION_JSON).content("{}");
                }

                mockMvc.perform(req)
                        .andExpect(status().isUnauthorized())
                        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                        .andExpect(jsonPath("$.status").value(401));
                protectedChecked++;
            }
        }

        assertThat(declaredPublicV1).isEqualTo(PUBLIC_V1_OPERATIONS);
        assertThat(protectedChecked).isGreaterThanOrEqualTo(30);
    }

    @Test
    @DisplayName("TC-SEC-102: role matrix returns 403 problem+json for every disallowed role across all features")
    void tcSec102RoleMatrixRejectsDisallowedRolesWith403() throws Exception {
        String adminToken = accessToken(mockMvc, ADMIN);
        String managerToken = accessToken(mockMvc, MANAGER);
        String recruitToken = accessToken(mockMvc, RECRUIT);

        long recruitId = currentUserId(recruitToken);

        // Manager creates a task for their recruit so we can verify recruit cannot edit/delete manager-created tasks.
        long managerTaskId = createTask(managerToken, recruitId, "Manager assigned task");
        // Recruit creates an OPEN issue and a comment so we can verify role restrictions on issues & comments.
        long recruitIssueId = createIssue(recruitToken, "Recruit issue", "Issue body");
        long recruitCommentId = createIssueComment(recruitToken, recruitIssueId, "Recruit comment");
        // Manager creates feedback for recruit so we can verify delete restriction.
        long feedbackId = createFeedback(managerToken, recruitId, "Good progress", 4);

        // --- Users ---
        expectForbidden(get("/api/v1/users").header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)));
        String createUserBody = json(Map.of(
                "email", uniqueEmail(),
                "fullName", "Unauthorized Create",
                "role", "RECRUIT",
                "temporaryPassword", DEV_PASSWORD));
        expectForbidden(postJson("/api/v1/users", recruitToken, createUserBody));
        expectForbidden(postJson("/api/v1/users", managerToken, createUserBody));

        String updateUserBody = json(Map.of(
                "email", uniqueEmail(),
                "fullName", "Unauthorized Update",
                "role", "RECRUIT"));
        expectForbidden(putJson("/api/v1/users/" + recruitId, recruitToken, updateUserBody));
        expectForbidden(putJson("/api/v1/users/" + recruitId, managerToken, updateUserBody));

        String assignManagerBody = json(Map.of("managerId", 2));
        expectForbidden(putJson("/api/v1/users/" + recruitId + "/manager", recruitToken, assignManagerBody));
        expectForbidden(putJson("/api/v1/users/" + recruitId + "/manager", managerToken, assignManagerBody));

        String statusBody = json(Map.of("active", false));
        expectForbidden(putJson("/api/v1/users/" + recruitId + "/status", recruitToken, statusBody));
        expectForbidden(putJson("/api/v1/users/" + recruitId + "/status", managerToken, statusBody));

        expectForbidden(post("/api/v1/users/" + recruitId + "/password-reset")
                .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)));
        expectForbidden(post("/api/v1/users/" + recruitId + "/password-reset")
                .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)));

        // --- Tasks ---
        String updateTaskBody = json(Map.of(
                "title", "Attempted edit",
                "description", "Blocked",
                "category", "ACCESS_SETUP"));
        expectForbidden(putJson("/api/v1/tasks/" + managerTaskId, recruitToken, updateTaskBody));
        expectForbidden(delete("/api/v1/tasks/" + managerTaskId)
                .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)));

        // --- Issues ---
        String createIssueBody = json(Map.of(
                "title", "Non-recruit issue",
                "description", "Should be forbidden",
                "priority", "LOW"));
        expectForbidden(postJson("/api/v1/issues", managerToken, createIssueBody));
        expectForbidden(postJson("/api/v1/issues", adminToken, createIssueBody));

        String updateIssueBody = json(Map.of(
                "title", "Manager edit issue",
                "description", "Should be forbidden",
                "priority", "MEDIUM"));
        expectForbidden(putJson("/api/v1/issues/" + recruitIssueId, managerToken, updateIssueBody));

        expectForbidden(patchJson(
                "/api/v1/issues/" + recruitIssueId + "/status",
                recruitToken,
                json(Map.of("status", "IN_PROGRESS"))));

        expectForbidden(delete("/api/v1/issues/" + recruitIssueId)
                .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)));
        expectForbidden(delete("/api/v1/issues/" + recruitIssueId)
                .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)));

        String editCommentBody = json(Map.of("body", "Edited by non-author"));
        expectForbidden(putJson(
                "/api/v1/issues/" + recruitIssueId + "/comments/" + recruitCommentId, managerToken, editCommentBody));
        expectForbidden(putJson(
                "/api/v1/issues/" + recruitIssueId + "/comments/" + recruitCommentId, adminToken, editCommentBody));
        expectForbidden(delete("/api/v1/issues/" + recruitIssueId + "/comments/" + recruitCommentId)
                .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)));

        // --- Feedback ---
        String createFeedbackBody = json(Map.of(
                "recipientId", recruitId,
                "body", "Admin cannot post feedback",
                "rating", 5));
        expectForbidden(postJson("/api/v1/feedback", adminToken, createFeedbackBody));
        expectForbidden(delete("/api/v1/feedback/" + feedbackId)
                .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)));
        expectForbidden(delete("/api/v1/feedback/" + feedbackId)
                .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)));

        // --- Dashboard ---
        expectForbidden(get("/api/v1/dashboard/recruits").header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)));

        // --- Reports ---
        for (String reportPath : List.of(
                "/api/v1/reports/recruit-progress",
                "/api/v1/reports/tasks",
                "/api/v1/reports/issues",
                "/api/v1/reports/feedback")) {
            expectForbidden(get(reportPath).header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)));
        }
    }

    @Test
    @DisplayName("TC-SEC-103: tampered, expired, and wrong-signature JWTs are rejected with 401")
    void tcSec103TamperedExpiredAndWrongSignatureJwtRejected() throws Exception {
        String validToken = accessToken(mockMvc, RECRUIT);
        long recruitId = currentUserId(validToken);

        // 1. Tampered payload (escalate role claim to ADMIN without re-signing)
        String[] parts = validToken.split("\\.");
        assertThat(parts).hasSize(3);
        String decodedPayload = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
        String tamperedPayloadJson = decodedPayload.replace("RECRUIT", "ADMIN");
        String tamperedPayloadB64 = Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(tamperedPayloadJson.getBytes(StandardCharsets.UTF_8));
        String tamperedToken = parts[0] + "." + tamperedPayloadB64 + "." + parts[2];

        expectUnauthorized(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, bearer(tamperedToken)));

        // 2. Expired JWT (well beyond Spring's 60s clock skew)
        Instant past = Instant.now().minusSeconds(300);
        JwtClaimsSet expiredClaims = JwtClaimsSet.builder()
                .issuer(JwtTokenService.ISSUER)
                .subject(String.valueOf(recruitId))
                .issuedAt(past.minusSeconds(60))
                .expiresAt(past)
                .claim(JwtTokenService.EMAIL_CLAIM, RECRUIT)
                .claim("role", Role.RECRUIT.name())
                .build();
        String expiredToken = jwtEncoder
                .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), expiredClaims))
                .getTokenValue();

        expectUnauthorized(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, bearer(expiredToken)));

        // 3. Wrong-signature JWT (signed with a different 256-bit secret)
        SecretKeySpec wrongKey = new SecretKeySpec(
                "different-signing-key-that-must-never-verify-0123456789".getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        JwtEncoder wrongEncoder = NimbusJwtEncoder.withSecretKey(wrongKey).build();
        Instant now = Instant.now();
        JwtClaimsSet validWindowClaims = JwtClaimsSet.builder()
                .issuer(JwtTokenService.ISSUER)
                .subject(String.valueOf(recruitId))
                .issuedAt(now)
                .expiresAt(now.plusSeconds(900))
                .claim(JwtTokenService.EMAIL_CLAIM, RECRUIT)
                .claim("role", Role.RECRUIT.name())
                .build();
        String wrongSigToken = wrongEncoder
                .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), validWindowClaims))
                .getTokenValue();

        expectUnauthorized(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, bearer(wrongSigToken)));

        // 4. Malformed token
        expectUnauthorized(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, bearer("not-a-valid-jwt")));
    }

    @Test
    @DisplayName("TC-SEC-104: active JWT of a deactivated user is immediately rejected with 401")
    void tcSec104DeactivatedUserActiveJwtRejected() throws Exception {
        String adminToken = accessToken(mockMvc, ADMIN);
        String email = uniqueEmail();
        JsonNode created = signup(mockMvc, email, DEV_PASSWORD);
        String userToken = created.get("accessToken").asString();
        long userId = created.get("user").get("id").asLong();

        // Works before deactivation
        mockMvc.perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, bearer(userToken)))
                .andExpect(status().isOk());

        // Admin deactivates the user
        mockMvc.perform(putJson("/api/v1/users/" + userId + "/status", adminToken, json(Map.of("active", false))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        // Previously valid JWT is now immediately rejected
        expectUnauthorized(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, bearer(userToken)));
        expectUnauthorized(get("/api/v1/tasks").header(HttpHeaders.AUTHORIZATION, bearer(userToken)));
    }

    @Test
    @DisplayName("TC-SEC-105: Recruit A cannot access, update, or delete Recruit B's task/issue/feedback/note (404)")
    void tcSec105RecruitCrossTenantIdorReturns404() throws Exception {
        String adminToken = accessToken(mockMvc, ADMIN);
        long managerId = currentUserId(accessToken(mockMvc, MANAGER));

        // Create Recruit A and Recruit B (both assigned to manager)
        JsonNode recruitA = createUserAsAdmin(adminToken, uniqueEmail(), "Recruit Alpha", Role.RECRUIT, managerId);
        JsonNode recruitB = createUserAsAdmin(adminToken, uniqueEmail(), "Recruit Beta", Role.RECRUIT, managerId);
        long recruitBId = recruitB.get("id").asLong();

        String tokenA = accessToken(mockMvc, recruitA.get("email").asString());
        String tokenB = accessToken(mockMvc, recruitB.get("email").asString());

        // Recruit B creates records across every feature
        long taskB = createTask(tokenB, null, "Recruit B private task");
        long issueB = createIssue(tokenB, "Recruit B issue", "Details for B");
        long commentB = createIssueComment(tokenB, issueB, "Comment by B");
        long feedbackB = createFeedback(tokenB, managerId, "Feedback from B to manager", 5);
        long noteB = createNote(tokenB, "Recruit B note", "Secret thoughts", true);

        // Recruit A -> Tasks of B
        expectNotFound(get("/api/v1/tasks/" + taskB).header(HttpHeaders.AUTHORIZATION, bearer(tokenA)));
        expectNotFound(putJson(
                "/api/v1/tasks/" + taskB,
                tokenA,
                json(Map.of("title", "Hijack", "description", "No", "category", "ACCESS_SETUP"))));
        expectNotFound(patchJson(
                "/api/v1/tasks/" + taskB + "/status", tokenA, json(Map.of("status", "IN_PROGRESS"))));
        expectNotFound(delete("/api/v1/tasks/" + taskB).header(HttpHeaders.AUTHORIZATION, bearer(tokenA)));
        expectNotFound(postJson(
                "/api/v1/tasks",
                tokenA,
                json(Map.of("recruitId", recruitBId, "title", "Inject", "category", "ACCESS_SETUP"))));

        // Recruit A -> Issues & comments of B
        expectNotFound(get("/api/v1/issues/" + issueB).header(HttpHeaders.AUTHORIZATION, bearer(tokenA)));
        expectNotFound(putJson(
                "/api/v1/issues/" + issueB,
                tokenA,
                json(Map.of("title", "Hijack", "description", "No", "priority", "HIGH"))));
        expectNotFound(patchJson(
                "/api/v1/issues/" + issueB + "/status", tokenA, json(Map.of("status", "CLOSED"))));
        expectNotFound(get("/api/v1/issues/" + issueB + "/comments").header(HttpHeaders.AUTHORIZATION, bearer(tokenA)));
        expectNotFound(postJson(
                "/api/v1/issues/" + issueB + "/comments", tokenA, json(Map.of("body", "Sneaky comment"))));
        expectNotFound(putJson(
                "/api/v1/issues/" + issueB + "/comments/" + commentB, tokenA, json(Map.of("body", "Sneaky edit"))));
        expectNotFound(delete("/api/v1/issues/" + issueB + "/comments/" + commentB)
                .header(HttpHeaders.AUTHORIZATION, bearer(tokenA)));

        // Recruit A -> Feedback of B
        expectNotFound(get("/api/v1/feedback/" + feedbackB).header(HttpHeaders.AUTHORIZATION, bearer(tokenA)));

        // Recruit A -> Note of B
        expectNotFound(get("/api/v1/notes/" + noteB).header(HttpHeaders.AUTHORIZATION, bearer(tokenA)));
        expectNotFound(putJson(
                "/api/v1/notes/" + noteB,
                tokenA,
                json(Map.of("title", "Hijack", "body", "No", "isPrivate", false))));
        expectNotFound(delete("/api/v1/notes/" + noteB).header(HttpHeaders.AUTHORIZATION, bearer(tokenA)));

        // Recruit A -> User profile of B
        expectNotFound(get("/api/v1/users/" + recruitBId).header(HttpHeaders.AUTHORIZATION, bearer(tokenA)));
    }

    @Test
    @DisplayName("TC-SEC-106: Manager accessing an unassigned recruit's tasks/issues/feedback/users/reports gets 404")
    void tcSec106ManagerAccessingUnassignedRecruitReturns404() throws Exception {
        String adminToken = accessToken(mockMvc, ADMIN);

        JsonNode manager1 = createUserAsAdmin(adminToken, uniqueEmail(), "Manager One", Role.MANAGER, null);
        JsonNode manager2 = createUserAsAdmin(adminToken, uniqueEmail(), "Manager Two", Role.MANAGER, null);
        long manager1Id = manager1.get("id").asLong();

        JsonNode recruitOfM1 =
                createUserAsAdmin(adminToken, uniqueEmail(), "Recruit Under M1", Role.RECRUIT, manager1Id);
        long recruitId = recruitOfM1.get("id").asLong();

        String recruitToken = accessToken(mockMvc, recruitOfM1.get("email").asString());
        String manager2Token = accessToken(mockMvc, manager2.get("email").asString());

        long taskId = createTask(recruitToken, null, "M1 recruit task");
        long issueId = createIssue(recruitToken, "M1 recruit issue", "Blocked");
        long feedbackId = createFeedback(recruitToken, manager1Id, "Feedback to M1", 5);
        long sharedNoteId = createNote(recruitToken, "Shared with M1", "Shared body", false);

        // Manager 2 -> User
        expectNotFound(get("/api/v1/users/" + recruitId).header(HttpHeaders.AUTHORIZATION, bearer(manager2Token)));

        // Manager 2 -> Tasks
        expectNotFound(get("/api/v1/tasks/" + taskId).header(HttpHeaders.AUTHORIZATION, bearer(manager2Token)));
        expectNotFound(putJson(
                "/api/v1/tasks/" + taskId,
                manager2Token,
                json(Map.of("title", "No", "description", "No", "category", "ACCESS_SETUP"))));
        expectNotFound(patchJson(
                "/api/v1/tasks/" + taskId + "/status", manager2Token, json(Map.of("status", "IN_PROGRESS"))));
        expectNotFound(delete("/api/v1/tasks/" + taskId).header(HttpHeaders.AUTHORIZATION, bearer(manager2Token)));
        expectNotFound(postJson(
                "/api/v1/tasks",
                manager2Token,
                json(Map.of("recruitId", recruitId, "title", "Unassigned", "category", "ACCESS_SETUP"))));

        // Manager 2 -> Issues
        expectNotFound(get("/api/v1/issues/" + issueId).header(HttpHeaders.AUTHORIZATION, bearer(manager2Token)));
        expectNotFound(patchJson(
                "/api/v1/issues/" + issueId + "/status", manager2Token, json(Map.of("status", "IN_PROGRESS"))));
        expectNotFound(
                get("/api/v1/issues/" + issueId + "/comments").header(HttpHeaders.AUTHORIZATION, bearer(manager2Token)));
        expectNotFound(postJson(
                "/api/v1/issues/" + issueId + "/comments", manager2Token, json(Map.of("body", "Unassigned comment"))));

        // Manager 2 -> Feedback
        expectNotFound(get("/api/v1/feedback/" + feedbackId).header(HttpHeaders.AUTHORIZATION, bearer(manager2Token)));
        expectNotFound(postJson(
                "/api/v1/feedback",
                manager2Token,
                json(Map.of("recipientId", recruitId, "body", "Unassigned feedback", "rating", 3))));

        // Manager 2 -> Shared note of unassigned recruit
        expectNotFound(get("/api/v1/notes/" + sharedNoteId).header(HttpHeaders.AUTHORIZATION, bearer(manager2Token)));

        // Manager 2 -> Reports scoped to unassigned recruitId
        for (String reportPath : List.of(
                "/api/v1/reports/recruit-progress?recruitId=" + recruitId,
                "/api/v1/reports/tasks?recruitId=" + recruitId,
                "/api/v1/reports/issues?recruitId=" + recruitId,
                "/api/v1/reports/feedback?recruitId=" + recruitId)) {
            expectNotFound(get(reportPath).header(HttpHeaders.AUTHORIZATION, bearer(manager2Token)));
        }
    }

    @Test
    @DisplayName("TC-SEC-107: private note requested by manager and admin returns 404 and never appears in lists")
    void tcSec107PrivateNoteHiddenFromManagerAndAdmin() throws Exception {
        String adminToken = accessToken(mockMvc, ADMIN);
        String managerToken = accessToken(mockMvc, MANAGER);
        String recruitToken = accessToken(mockMvc, RECRUIT);
        long recruitId = currentUserId(recruitToken);

        long privateNoteId = createNote(recruitToken, "Strictly private diary", "Confidential content", true);
        long sharedNoteId = createNote(recruitToken, "Shared diary entry", "Visible to manager", false);

        // Manager cannot read, update, or delete recruit's private note
        expectNotFound(get("/api/v1/notes/" + privateNoteId).header(HttpHeaders.AUTHORIZATION, bearer(managerToken)));
        expectNotFound(putJson(
                "/api/v1/notes/" + privateNoteId,
                managerToken,
                json(Map.of("title", "Overwrite", "body", "No", "isPrivate", false))));
        expectNotFound(
                delete("/api/v1/notes/" + privateNoteId).header(HttpHeaders.AUTHORIZATION, bearer(managerToken)));

        // Admin cannot read, update, or delete recruit's private note
        expectNotFound(get("/api/v1/notes/" + privateNoteId).header(HttpHeaders.AUTHORIZATION, bearer(adminToken)));
        expectNotFound(putJson(
                "/api/v1/notes/" + privateNoteId,
                adminToken,
                json(Map.of("title", "Overwrite", "body", "No", "isPrivate", false))));
        expectNotFound(delete("/api/v1/notes/" + privateNoteId).header(HttpHeaders.AUTHORIZATION, bearer(adminToken)));

        // Manager list sees shared note but NEVER private note
        List<Long> managerNoteIds = listNoteIds(managerToken, "/api/v1/notes?size=100");
        assertThat(managerNoteIds).contains(sharedNoteId).doesNotContain(privateNoteId);

        List<Long> managerFilteredIds = listNoteIds(managerToken, "/api/v1/notes?authorId=" + recruitId + "&size=100");
        assertThat(managerFilteredIds).contains(sharedNoteId).doesNotContain(privateNoteId);

        // Admin list NEVER sees recruit's private note
        List<Long> adminNoteIds = listNoteIds(adminToken, "/api/v1/notes?size=100");
        assertThat(adminNoteIds).doesNotContain(privateNoteId);

        List<Long> adminFilteredIds = listNoteIds(adminToken, "/api/v1/notes?authorId=" + recruitId + "&size=100");
        assertThat(adminFilteredIds).doesNotContain(privateNoteId);
    }

    @Test
    @DisplayName("TC-SEC-108: reset token reused, expired, or invalid returns 400; forgot-password identical 202")
    void tcSec108ResetTokenAbuseAndForgotPasswordUniformity() throws Exception {
        String email = uniqueEmail();
        signup(mockMvc, email, DEV_PASSWORD);

        // Forgot-password for unknown email returns 202 with empty body and sends nothing
        String unknownBody = mockMvc.perform(post("/api/v1/auth/password/forgot")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", uniqueEmail()))))
                .andExpect(status().isAccepted())
                .andReturn()
                .getResponse()
                .getContentAsString();
        verify(resetTokenSender, never()).send(any(), any(), any());

        // Forgot-password for known email returns identical 202 with empty body
        String knownBody = mockMvc.perform(post("/api/v1/auth/password/forgot")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", email))))
                .andExpect(status().isAccepted())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(knownBody).isEqualTo(unknownBody).isEmpty();

        String rawToken = captureSentResetToken();

        // First use succeeds (204)
        mockMvc.perform(post("/api/v1/auth/password/reset")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("token", rawToken, "newPassword", NEW_PASSWORD))))
                .andExpect(status().isNoContent());

        // Reuse of same token returns 400 problem+json
        mockMvc.perform(post("/api/v1/auth/password/reset")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("token", rawToken, "newPassword", "Another-Pass8!"))))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        // Expired token returns 400 problem+json
        clearInvocations(resetTokenSender);
        mockMvc.perform(post("/api/v1/auth/password/forgot")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", email))))
                .andExpect(status().isAccepted());
        String expiringToken = captureSentResetToken();
        jdbcTemplate.update(
                "UPDATE password_reset_tokens SET expires_at = ? "
                        + "WHERE user_id = (SELECT id FROM users WHERE email = ?) AND used_at IS NULL",
                Timestamp.from(Instant.now().minusSeconds(60)),
                email);

        mockMvc.perform(post("/api/v1/auth/password/reset")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("token", expiringToken, "newPassword", "Another-Pass9!"))))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        // Invalid / unknown token returns 400 problem+json
        mockMvc.perform(post("/api/v1/auth/password/reset")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("token", "invalid-random-token-value", "newPassword", "Another-Pass0!"))))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    @DisplayName("TC-SEC-109: no API response body contains passwordHash, password_hash, bcrypt hash, or raw reset token")
    void tcSec109NoApiResponseExposesPasswordHashOrRawResetToken() throws Exception {
        String adminToken = accessToken(mockMvc, ADMIN);
        String email = uniqueEmail();

        String signupResp = mockMvc.perform(post("/api/v1/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", email, "password", DEV_PASSWORD, "fullName", "Leak Check"))))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        JsonNode signupJson = read(signupResp);
        String userToken = signupJson.get("accessToken").asString();
        long userId = signupJson.get("user").get("id").asLong();

        String loginResp = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", email, "password", DEV_PASSWORD))))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        String meResp = mockMvc.perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, bearer(userToken)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        String updateMeResp = mockMvc.perform(
                        putJson("/api/v1/auth/me", userToken, json(Map.of("fullName", "Leak Check Updated"))))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        String usersListResp = mockMvc.perform(get("/api/v1/users").header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        String userGetResp = mockMvc.perform(
                        get("/api/v1/users/" + userId).header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        String triggerResetResp = mockMvc.perform(post("/api/v1/users/" + userId + "/password-reset")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isAccepted())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String rawResetToken = captureSentResetToken();

        for (String body : List.of(
                signupResp, loginResp, meResp, updateMeResp, usersListResp, userGetResp, triggerResetResp)) {
            assertThat(body)
                    .doesNotContainIgnoringCase("passwordHash")
                    .doesNotContainIgnoringCase("password_hash")
                    .doesNotContain("$2a$")
                    .doesNotContain("$2b$")
                    .doesNotContain(rawResetToken);
        }
    }

    @Test
    @DisplayName("TC-SEC-110: HTML/script and SQL meta-characters are stored safely as text with no 500")
    void tcSec110HtmlScriptAndSqlMetaCharactersStoredSafely() throws Exception {
        String adminToken = accessToken(mockMvc, ADMIN);
        String recruitToken = accessToken(mockMvc, RECRUIT);

        // Task with XSS title and SQLi description
        String taskBody = mockMvc.perform(postJson(
                        "/api/v1/tasks",
                        recruitToken,
                        json(Map.of(
                                "title", XSS_PAYLOAD,
                                "description", SQLI_PAYLOAD,
                                "category", "ACCESS_SETUP"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value(XSS_PAYLOAD))
                .andExpect(jsonPath("$.description").value(SQLI_PAYLOAD))
                .andReturn()
                .getResponse()
                .getContentAsString();
        long taskId = read(taskBody).get("id").asLong();

        mockMvc.perform(get("/api/v1/tasks/" + taskId).header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value(XSS_PAYLOAD))
                .andExpect(jsonPath("$.description").value(SQLI_PAYLOAD));

        // Issue & comment with XSS / SQLi payloads
        String issueBody = mockMvc.perform(postJson(
                        "/api/v1/issues",
                        recruitToken,
                        json(Map.of(
                                "title", SQLI_PAYLOAD,
                                "description", XSS_PAYLOAD,
                                "priority", "LOW"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value(SQLI_PAYLOAD))
                .andExpect(jsonPath("$.description").value(XSS_PAYLOAD))
                .andReturn()
                .getResponse()
                .getContentAsString();
        long issueId = read(issueBody).get("id").asLong();

        mockMvc.perform(postJson(
                        "/api/v1/issues/" + issueId + "/comments",
                        recruitToken,
                        json(Map.of("body", XSS_PAYLOAD + " " + SQLI_PAYLOAD))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.body").value(XSS_PAYLOAD + " " + SQLI_PAYLOAD));

        // Note with XSS title and SQLi body, plus search query with SQL meta-characters
        String noteBody = mockMvc.perform(postJson(
                        "/api/v1/notes",
                        recruitToken,
                        json(Map.of("title", XSS_PAYLOAD, "body", SQLI_PAYLOAD, "isPrivate", true))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value(XSS_PAYLOAD))
                .andExpect(jsonPath("$.body").value(SQLI_PAYLOAD))
                .andReturn()
                .getResponse()
                .getContentAsString();
        long noteId = read(noteBody).get("id").asLong();

        mockMvc.perform(get("/api/v1/notes/" + noteId).header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value(XSS_PAYLOAD))
                .andExpect(jsonPath("$.body").value(SQLI_PAYLOAD));

        // Search endpoints with SQL injection string must return 200 (no 500) and not dump unrelated rows
        mockMvc.perform(get("/api/v1/notes")
                        .param("q", SQLI_PAYLOAD)
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(noteId));

        mockMvc.perform(get("/api/v1/users")
                        .param("q", SQLI_PAYLOAD)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());
    }

    // --- Helper methods ---

    @SuppressWarnings("unchecked")
    private static Map<String, Object> readOpenApiSpec() throws IOException {
        try (InputStream in = Files.newInputStream(OPENAPI_CONTRACT)) {
            return new Yaml().load(in);
        }
    }

    private ResultActions expectUnauthorized(MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request)
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401));
    }

    private ResultActions expectForbidden(MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request)
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(403));
    }

    private ResultActions expectNotFound(MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request)
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(404));
    }

    private static MockHttpServletRequestBuilder postJson(String url, String token, String body) {
        return post(url)
                .header(HttpHeaders.AUTHORIZATION, bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    private static MockHttpServletRequestBuilder putJson(String url, String token, String body) {
        return put(url)
                .header(HttpHeaders.AUTHORIZATION, bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    private static MockHttpServletRequestBuilder patchJson(String url, String token, String body) {
        return patch(url)
                .header(HttpHeaders.AUTHORIZATION, bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    private long currentUserId(String token) throws Exception {
        String body = mockMvc.perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return read(body).get("id").asLong();
    }

    private JsonNode createUserAsAdmin(
            String adminToken, String email, String fullName, Role role, Long managerId) throws Exception {
        var payload = new java.util.LinkedHashMap<String, Object>();
        payload.put("email", email);
        payload.put("fullName", fullName);
        payload.put("role", role.name());
        if (managerId != null) {
            payload.put("managerId", managerId);
        }
        payload.put("temporaryPassword", DEV_PASSWORD);
        String body = mockMvc.perform(postJson("/api/v1/users", adminToken, json(payload)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return read(body);
    }

    private long createTask(String token, Long recruitId, String title) throws Exception {
        var payload = new java.util.LinkedHashMap<String, Object>();
        if (recruitId != null) {
            payload.put("recruitId", recruitId);
        }
        payload.put("title", title);
        payload.put("description", "Security test task");
        payload.put("category", "ACCESS_SETUP");
        String body = mockMvc.perform(postJson("/api/v1/tasks", token, json(payload)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return read(body).get("id").asLong();
    }

    private long createIssue(String token, String title, String description) throws Exception {
        String body = mockMvc.perform(postJson(
                        "/api/v1/issues",
                        token,
                        json(Map.of("title", title, "description", description, "priority", "MEDIUM"))))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return read(body).get("id").asLong();
    }

    private long createIssueComment(String token, long issueId, String commentBody) throws Exception {
        String body = mockMvc.perform(postJson(
                        "/api/v1/issues/" + issueId + "/comments", token, json(Map.of("body", commentBody))))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return read(body).get("id").asLong();
    }

    private long createFeedback(String token, long recipientId, String feedbackBody, int rating) throws Exception {
        String body = mockMvc.perform(postJson(
                        "/api/v1/feedback",
                        token,
                        json(Map.of("recipientId", recipientId, "body", feedbackBody, "rating", rating))))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return read(body).get("id").asLong();
    }

    private long createNote(String token, String title, String noteBody, boolean isPrivate) throws Exception {
        String body = mockMvc.perform(postJson(
                        "/api/v1/notes",
                        token,
                        json(Map.of("title", title, "body", noteBody, "isPrivate", isPrivate))))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return read(body).get("id").asLong();
    }

    private List<Long> listNoteIds(String token, String url) throws Exception {
        String body = mockMvc.perform(get(url).header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        JsonNode items = read(body).get("items");
        List<Long> ids = new java.util.ArrayList<>();
        for (JsonNode item : items) {
            ids.add(item.get("id").asLong());
        }
        return ids;
    }

    private String captureSentResetToken() {
        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        ArgumentCaptor<String> linkCaptor = ArgumentCaptor.forClass(String.class);
        verify(resetTokenSender, times(1)).send(userCaptor.capture(), linkCaptor.capture(), any());
        String link = linkCaptor.getValue();
        int idx = link.indexOf("token=");
        assertThat(idx).isGreaterThanOrEqualTo(0);
        return link.substring(idx + "token=".length());
    }
}
