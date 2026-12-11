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
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;

/**
 * Security V2 test matrix covering TC-SEC-111 through TC-SEC-113 (anonymous feedback zero-identity leakage,
 * search privacy isolation for anonymous feedback &amp; G9 private notes, and XSS payload handling in search).
 */
@SpringBootTest
@AutoConfigureMockMvc
class SecurityV2MatrixTest {

    private static final String XSS_SCRIPT_PAYLOAD = "<script>window.__xss=1</script>";
    private static final String XSS_IMG_PAYLOAD = "<img src=x onerror=alert(1)>";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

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
    @DisplayName(
            "TC-SEC-111: zero anonymous recruit identity leakage across feedback, summary, reports (JSON & CSV), and search")
    void tcSec111ZeroIdentityLeakageAcrossAllEndpoints() throws Exception {
        String adminToken = accessToken(mockMvc, ADMIN);

        // Create an isolated manager with a 3-recruit cohort so anonymous summary is k-anonymous eligible (k >= 3).
        TestAccount cohortManager = createUser(adminToken, "SecV2 Cohort Manager", "MANAGER", null);
        createUser(adminToken, "SecV2 Peer One", "RECRUIT", cohortManager.id());
        createUser(adminToken, "SecV2 Peer Two", "RECRUIT", cohortManager.id());

        // Create the anonymous recruit last so its numeric ID is distinct from cohortSize (3), rating (5), counts (0/1).
        String anonFullName = "ZetaShadow AnonRecruit";
        TestAccount anonRecruit = createUser(adminToken, anonFullName, "RECRUIT", cohortManager.id());
        String anonIdStr = String.valueOf(anonRecruit.id());

        String anonMarker = "AnonFeedbackLeakCheck" + UUID.randomUUID().toString().replaceAll("[^a-zA-Z]", "");
        JsonNode created = createFeedback(anonRecruit.token(), cohortManager.id(), 5, anonMarker, true);
        long feedbackId = created.get("id").asLong();
        assertThat(created.get("anonymous").asBoolean()).isTrue();
        assertThat(created.get("authorId").asLong()).isEqualTo(anonRecruit.id());

        // 1. GET /api/v1/feedback (list + authorId anti-probe)
        String managerListBody = mockMvc.perform(
                        get("/api/v1/feedback").param("size", "100").header(HttpHeaders.AUTHORIZATION, bearer(cohortManager.token())))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertNoIdentityTokens(managerListBody, anonIdStr, anonFullName, anonRecruit.email(), feedbackId);
        assertThat(managerListBody).doesNotContain(anonMarker);

        String managerProbeBody = mockMvc.perform(get("/api/v1/feedback")
                        .param("authorId", anonIdStr)
                        .header(HttpHeaders.AUTHORIZATION, bearer(cohortManager.token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertNoIdentityTokens(managerProbeBody, anonIdStr, anonFullName, anonRecruit.email(), feedbackId);
        assertThat(managerProbeBody).doesNotContain(anonMarker);

        String adminListBody = mockMvc.perform(
                        get("/api/v1/feedback").param("size", "100").header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(adminListBody).contains(anonMarker);
        assertNoIdentityTokens(adminListBody, anonIdStr, anonFullName, anonRecruit.email(), feedbackId);

        String adminProbeBody = mockMvc.perform(get("/api/v1/feedback")
                        .param("authorId", anonIdStr)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertNoIdentityTokens(adminProbeBody, anonIdStr, anonFullName, anonRecruit.email(), feedbackId);
        assertThat(adminProbeBody).doesNotContain(anonMarker);

        // 2. GET /api/v1/feedback/{id}
        String managerGetBody = mockMvc.perform(
                        get("/api/v1/feedback/{id}", feedbackId).header(HttpHeaders.AUTHORIZATION, bearer(cohortManager.token())))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertNoIdentityTokens(managerGetBody, anonIdStr, anonFullName, anonRecruit.email(), feedbackId);
        assertThat(managerGetBody).doesNotContain(anonMarker);

        String adminGetBody = mockMvc.perform(
                        get("/api/v1/feedback/{id}", feedbackId).header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.anonymous").value(true))
                .andExpect(jsonPath("$.authorId").isEmpty())
                .andExpect(jsonPath("$.authorName").value("Anonymous"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(adminGetBody).contains(anonMarker);
        assertNoIdentityTokens(adminGetBody, anonIdStr, anonFullName, anonRecruit.email(), feedbackId);

        // 3. GET /api/v1/feedback/anonymous-summary
        for (String token : new String[] {cohortManager.token(), adminToken}) {
            String summaryBody = mockMvc.perform(
                            get("/api/v1/feedback/anonymous-summary").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.eligible").value(true))
                    .andReturn()
                    .getResponse()
                    .getContentAsString();
            assertThat(summaryBody).contains(anonMarker);
            assertNoIdentityTokens(summaryBody, anonIdStr, anonFullName, anonRecruit.email(), null);
        }

        // 4. GET /api/v1/reports/feedback (JSON & CSV)
        for (String token : new String[] {cohortManager.token(), adminToken}) {
            String reportJson = mockMvc.perform(get("/api/v1/reports/feedback")
                            .accept(MediaType.APPLICATION_JSON)
                            .header(HttpHeaders.AUTHORIZATION, bearer(token)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.anonymousSummary.eligible").value(true))
                    .andReturn()
                    .getResponse()
                    .getContentAsString();
            JsonNode reportNode = read(reportJson);
            String anonSummaryJson = reportNode.get("anonymousSummary").toString();
            String itemsJson = reportNode.get("items").toString();

            // anonymousSummary carries the anonymous comment but never any identity fields/values.
            assertThat(anonSummaryJson).contains(anonMarker);
            assertNoIdentityTokens(anonSummaryJson, anonIdStr, anonFullName, anonRecruit.email(), null);

            // Per-recruit items never include anonymous feedback text or attribute counts to the anonymous recruit.
            assertThat(itemsJson).doesNotContain(anonMarker);
            for (JsonNode item : reportNode.get("items")) {
                if (item.get("recruitId").asLong() == anonRecruit.id()) {
                    assertThat(item.get("feedbackCount").asLong()).isZero();
                    assertThat(item.get("ratedFeedbackCount").asLong()).isZero();
                }
            }

            // Filtering by recruitId suppresses anonymousSummary so a single recruit cannot be de-anonymized.
            String singleRecruitReportJson = mockMvc.perform(get("/api/v1/reports/feedback")
                            .param("recruitId", anonIdStr)
                            .accept(MediaType.APPLICATION_JSON)
                            .header(HttpHeaders.AUTHORIZATION, bearer(token)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.anonymousSummary.eligible").value(false))
                    .andExpect(jsonPath("$.anonymousSummary.comments").isEmpty())
                    .andReturn()
                    .getResponse()
                    .getContentAsString();
            assertThat(singleRecruitReportJson).doesNotContain(anonMarker);

            // CSV export excludes anonymous feedback comments and attributes 0 counts to the anonymous recruit.
            String reportCsv = mockMvc.perform(get("/api/v1/reports/feedback")
                            .accept("text/csv")
                            .header(HttpHeaders.AUTHORIZATION, bearer(token)))
                    .andExpect(status().isOk())
                    .andExpect(content().contentTypeCompatibleWith("text/csv"))
                    .andReturn()
                    .getResponse()
                    .getContentAsString();
            assertThat(reportCsv).doesNotContain(anonMarker);
            assertThat(reportCsv).contains(anonIdStr + "," + anonFullName + "," + anonRecruit.email() + ",0,0,");
        }

        // Unrelated manager gets neither identity nor anonymous comment in feedback report JSON or CSV.
        String seedManagerToken = accessToken(mockMvc, MANAGER);
        String otherManagerReportJson = mockMvc.perform(get("/api/v1/reports/feedback")
                        .accept(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, bearer(seedManagerToken)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertNoIdentityTokens(otherManagerReportJson, anonIdStr, anonFullName, anonRecruit.email(), null);
        assertThat(otherManagerReportJson).doesNotContain(anonMarker);

        String otherManagerReportCsv = mockMvc.perform(get("/api/v1/reports/feedback")
                        .accept("text/csv")
                        .header(HttpHeaders.AUTHORIZATION, bearer(seedManagerToken)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertNoIdentityTokens(otherManagerReportCsv, anonIdStr, anonFullName, anonRecruit.email(), null);
        assertThat(otherManagerReportCsv).doesNotContain(anonMarker);

        // 5. GET /api/v1/search
        for (String token : new String[] {cohortManager.token(), adminToken}) {
            String searchBody = mockMvc.perform(get("/api/v1/search")
                            .param("q", anonMarker)
                            .header(HttpHeaders.AUTHORIZATION, bearer(token)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalMatches").value(0))
                    .andReturn()
                    .getResponse()
                    .getContentAsString();
            assertNoIdentityTokens(searchBody, anonIdStr, anonFullName, anonRecruit.email(), null);
        }
    }

    @Test
    @DisplayName(
            "TC-SEC-112: anonymous feedback and G9 private notes cannot be discovered via /api/v1/search, and V2 auth gates hold")
    void tcSec112SearchPrivacyIsolationAndV2AuthGates() throws Exception {
        // Unauthenticated requests to V2 endpoints must return 401 problem+json.
        mockMvc.perform(get("/api/v1/search").param("q", "onboarding"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        mockMvc.perform(get("/api/v1/feedback/anonymous-summary"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        // Recruit calling anonymous-summary must receive 403 problem+json.
        String seedRecruitToken = accessToken(mockMvc, RECRUIT);
        mockMvc.perform(get("/api/v1/feedback/anonymous-summary")
                        .header(HttpHeaders.AUTHORIZATION, bearer(seedRecruitToken)))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        String adminToken = accessToken(mockMvc, ADMIN);
        TestAccount manager = createUser(adminToken, "SecV2 Search Manager", "MANAGER", null);
        TestAccount recruit = createUser(adminToken, "SecV2 Search Recruit", "RECRUIT", manager.id());

        String anonFeedbackToken = "AnonSearchSecret-" + UUID.randomUUID();
        String publicFeedbackToken = "PublicSearchControl-" + UUID.randomUUID();
        String privateNoteToken = "PrivateNoteSecret-" + UUID.randomUUID();
        String sharedNoteToken = "SharedNoteControl-" + UUID.randomUUID();

        createFeedback(recruit.token(), manager.id(), 4, anonFeedbackToken, true);
        createFeedback(recruit.token(), manager.id(), 5, publicFeedbackToken, false);
        createNote(recruit.token(), "Private " + privateNoteToken, "Body " + privateNoteToken, true);
        createNote(recruit.token(), "Shared " + sharedNoteToken, "Body " + sharedNoteToken, false);

        // Manager and Admin cannot discover anonymous feedback via /api/v1/search.
        for (String token : new String[] {manager.token(), adminToken}) {
            mockMvc.perform(get("/api/v1/search")
                            .param("q", anonFeedbackToken)
                            .header(HttpHeaders.AUTHORIZATION, bearer(token)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalMatches").value(0))
                    .andExpect(jsonPath("$.groups[?(@.type=='FEEDBACK')].items[0]").doesNotExist());

            // Control: non-anonymous feedback IS discoverable by Manager and Admin.
            mockMvc.perform(get("/api/v1/search")
                            .param("q", publicFeedbackToken)
                            .header(HttpHeaders.AUTHORIZATION, bearer(token)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalMatches").value(1));

            // Manager and Admin cannot discover G9 private diary notes via /api/v1/search.
            mockMvc.perform(get("/api/v1/search")
                            .param("q", privateNoteToken)
                            .header(HttpHeaders.AUTHORIZATION, bearer(token)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalMatches").value(0))
                    .andExpect(jsonPath("$.groups[?(@.type=='NOTE')].items[0]").doesNotExist());

            // Control: shared diary note IS discoverable by Manager and Admin.
            mockMvc.perform(get("/api/v1/search")
                            .param("q", sharedNoteToken)
                            .header(HttpHeaders.AUTHORIZATION, bearer(token)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalMatches").value(1));
        }

        // Author recruit CAN still find their own anonymous feedback and private note.
        mockMvc.perform(get("/api/v1/search")
                        .param("q", anonFeedbackToken)
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruit.token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalMatches").value(1));

        mockMvc.perform(get("/api/v1/search")
                        .param("q", privateNoteToken)
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruit.token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalMatches").value(1));
    }

    @Test
    @DisplayName("TC-SEC-113 (API): XSS payloads in search query and matched records return safe JSON without 500")
    void tcSec113XssPayloadsInSearchApiReturnSafeJson() throws Exception {
        String adminToken = accessToken(mockMvc, ADMIN);
        TestAccount manager = createUser(adminToken, "SecV2 XSS Manager", "MANAGER", null);
        TestAccount recruit = createUser(adminToken, "SecV2 XSS Recruit", "RECRUIT", manager.id());

        mockMvc.perform(post("/api/v1/tasks")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruit.token()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "title", "Task " + XSS_SCRIPT_PAYLOAD,
                                "description", "Desc " + XSS_IMG_PAYLOAD,
                                "category", "ACCESS_SETUP"))))
                .andExpect(status().isCreated());

        createNote(recruit.token(), "Note " + XSS_IMG_PAYLOAD, "Body " + XSS_SCRIPT_PAYLOAD, false);
        createFeedback(recruit.token(), manager.id(), 4, "Feedback " + XSS_SCRIPT_PAYLOAD, false);

        for (String payload : new String[] {XSS_SCRIPT_PAYLOAD, XSS_IMG_PAYLOAD}) {
            String response = mockMvc.perform(get("/api/v1/search")
                            .param("q", payload)
                            .header(HttpHeaders.AUTHORIZATION, bearer(recruit.token())))
                    .andExpect(status().isOk())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                    .andExpect(jsonPath("$.query").value(payload))
                    .andReturn()
                    .getResponse()
                    .getContentAsString();
            JsonNode root = read(response);
            assertThat(root.get("totalMatches").asLong()).isGreaterThanOrEqualTo(2L);
        }
    }

    private static void assertNoIdentityTokens(
            String rawBody, String userId, String fullName, String email, Long allowedFeedbackId) {
        assertThat(rawBody).doesNotContain(fullName);
        assertThat(rawBody).doesNotContain(email);
        assertThat(rawBody).doesNotContain("\"authorId\":" + userId);
        assertThat(rawBody).doesNotContain("\"recruitId\":" + userId);
        // Strip ISO-8601 timestamps and the feedback record's own ID/instance path so numeric ID checks are flake-free.
        String scrubbed = rawBody.replaceAll("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?Z?", "");
        if (allowedFeedbackId != null) {
            scrubbed = scrubbed
                    .replace("\"id\":" + allowedFeedbackId, "")
                    .replace("/api/v1/feedback/" + allowedFeedbackId, "")
                    .replace("Feedback " + allowedFeedbackId, "");
        }
        assertThat(scrubbed).doesNotMatch("(?s).*\\b" + userId + "\\b.*");
    }

    private TestAccount createUser(String adminToken, String fullName, String role, Long managerId) throws Exception {
        String email = "secv2-" + role.toLowerCase() + "-" + UUID.randomUUID() + "@example.test";
        Map<String, Object> body = managerId == null
                ? Map.of("email", email, "fullName", fullName, "role", role, "temporaryPassword", DEV_PASSWORD)
                : Map.of(
                        "email", email,
                        "fullName", fullName,
                        "role", role,
                        "temporaryPassword", DEV_PASSWORD,
                        "managerId", managerId);
        String createdBody = mockMvc.perform(post("/api/v1/users")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(body)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        long id = read(createdBody).get("id").asLong();
        String token = login(mockMvc, email, DEV_PASSWORD).get("accessToken").asString();
        return new TestAccount(id, email, token);
    }

    private JsonNode createFeedback(String token, long recipientId, int rating, String body, boolean anonymous)
            throws Exception {
        String response = mockMvc.perform(post("/api/v1/feedback")
                        .header(HttpHeaders.AUTHORIZATION, bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "recipientId", recipientId,
                                "rating", rating,
                                "body", body,
                                "anonymous", anonymous))))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return read(response);
    }

    private void createNote(String token, String title, String body, boolean isPrivate) throws Exception {
        mockMvc.perform(post("/api/v1/notes")
                        .header(HttpHeaders.AUTHORIZATION, bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", title, "body", body, "isPrivate", isPrivate))))
                .andExpect(status().isCreated());
    }

    private record TestAccount(long id, String email, String token) {}
}
