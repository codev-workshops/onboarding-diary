package com.codev.diary.search;

import static com.codev.diary.support.AuthTestSupport.ADMIN;
import static com.codev.diary.support.AuthTestSupport.DEV_PASSWORD;
import static com.codev.diary.support.AuthTestSupport.MANAGER;
import static com.codev.diary.support.AuthTestSupport.RECRUIT;
import static com.codev.diary.support.AuthTestSupport.accessToken;
import static com.codev.diary.support.AuthTestSupport.bearer;
import static com.codev.diary.support.AuthTestSupport.json;
import static com.codev.diary.support.AuthTestSupport.read;
import static com.codev.diary.support.AuthTestSupport.uniqueEmail;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;

@SpringBootTest
@AutoConfigureMockMvc
class SearchControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @AfterEach
    void cleanUp() {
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
    void unauthenticatedRequestReturns401ProblemJson() throws Exception {
        mockMvc.perform(get("/api/v1/search").param("q", "onboarding"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void validationErrorsReturn400ProblemJsonWithFieldErrors() throws Exception {
        String token = accessToken(mockMvc, RECRUIT);

        // Missing q
        mockMvc.perform(get("/api/v1/search").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors[0].field").value("q"));

        // Blank q
        mockMvc.perform(get("/api/v1/search").param("q", "   ").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors[0].field").value("q"));

        // Too short q (< 2)
        mockMvc.perform(get("/api/v1/search").param("q", "a").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("q"));

        // Too long q (> 100)
        mockMvc.perform(get("/api/v1/search")
                        .param("q", "x".repeat(101))
                        .header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("q"));

        // from after to
        mockMvc.perform(get("/api/v1/search")
                        .param("q", "setup")
                        .param("from", "2026-06-10")
                        .param("to", "2026-06-01")
                        .header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors[0].field").value("from"));

        // limitPerType out of range (0 and 21)
        mockMvc.perform(get("/api/v1/search")
                        .param("q", "setup")
                        .param("limitPerType", "0")
                        .header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("limitPerType"));

        mockMvc.perform(get("/api/v1/search")
                        .param("q", "setup")
                        .param("limitPerType", "21")
                        .header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("limitPerType"));

        // Invalid types enum
        mockMvc.perform(get("/api/v1/search")
                        .param("q", "setup")
                        .param("types", "BOGUS")
                        .header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void enforcesRoleScopingAndG9PrivateNotesAcrossAllRoles() throws Exception {
        String adminToken = accessToken(mockMvc, ADMIN);
        String manager1Token = accessToken(mockMvc, MANAGER);
        String recruit1Token = accessToken(mockMvc, RECRUIT);

        long adminId = userIdByEmail(ADMIN);
        long manager1Id = userIdByEmail(MANAGER);
        long recruit1Id = userIdByEmail(RECRUIT);

        // Create second manager + second recruit in a separate team
        long manager2Id = createUserAsAdmin(adminToken, uniqueEmail(), "Manager Two", "MANAGER", null);
        long recruit2Id = createUserAsAdmin(adminToken, uniqueEmail(), "Recruit Two", "RECRUIT", manager2Id);

        LocalDateTime ts = LocalDateTime.of(2026, 5, 15, 10, 0);
        LocalDate noteDate = LocalDate.of(2026, 5, 15);

        // Tasks
        long taskR1 = insertTask(recruit1Id, recruit1Id, "Phoenix task for R1", "Setup Phoenix env", ts);
        long taskR2 = insertTask(recruit2Id, recruit2Id, "Phoenix task for R2", "Other team task", ts);

        // Issues
        long issueR1 = insertIssue(recruit1Id, manager1Id, "Phoenix issue R1", "VPN fails for Phoenix", ts);
        long issueR2 = insertIssue(recruit2Id, manager2Id, "Phoenix issue R2", "Other team issue", ts);
        long issueAssignedToM1 =
                insertIssue(recruit2Id, manager1Id, "Phoenix cross-assigned", "Assigned to M1", ts);

        // Feedback
        long fbM1ToR1 = insertFeedback(manager1Id, recruit1Id, "MANAGER_TO_RECRUIT", 5, "Great Phoenix work", ts);
        long fbR1ToM1 = insertFeedback(recruit1Id, manager1Id, "RECRUIT_TO_MANAGER", null, "Thanks for Phoenix help", ts);
        long fbM2ToR2 = insertFeedback(manager2Id, recruit2Id, "MANAGER_TO_RECRUIT", 4, "Other team Phoenix feedback", ts);

        // Notes (G9 privacy)
        long noteR1Private = insertNote(recruit1Id, noteDate, "Phoenix private R1", "Secret Phoenix thoughts", true, ts);
        long noteR1Shared = insertNote(recruit1Id, noteDate, "Phoenix shared R1", "Shared Phoenix summary", false, ts);
        long noteR2Private = insertNote(recruit2Id, noteDate, "Phoenix private R2", "Secret R2", true, ts);
        long noteR2Shared = insertNote(recruit2Id, noteDate, "Phoenix shared R2", "Shared R2", false, ts);
        long noteM1Private = insertNote(manager1Id, noteDate, "Phoenix manager private", "Manager private diary", true, ts);
        long noteAdminPrivate = insertNote(adminId, noteDate, "Phoenix admin private", "Admin private diary", true, ts);

        // --- RECRUIT (recruit1) ---
        JsonNode recruitRes = performSearch(recruit1Token, "phoenix");
        assertThat(recruitRes.get("query").asString()).isEqualTo("phoenix");
        assertThat(groupIds(recruitRes, "TASK")).containsExactly(taskR1);
        assertThat(groupIds(recruitRes, "ISSUE")).containsExactly(issueR1);
        assertThat(groupIds(recruitRes, "FEEDBACK")).containsExactlyInAnyOrder(fbM1ToR1, fbR1ToM1);
        assertThat(groupIds(recruitRes, "NOTE")).containsExactlyInAnyOrder(noteR1Private, noteR1Shared);
        assertThat(recruitRes.get("totalMatches").asLong()).isEqualTo(6L);

        // Verify targetUrl conventions and highlights
        JsonNode taskHit = findGroup(recruitRes, "TASK").get("items").get(0);
        assertThat(taskHit.get("targetUrl").asString()).isEqualTo("/tasks?highlight=" + taskR1);
        assertThat(taskHit.get("titleHighlights").size()).isEqualTo(1);
        int tStart = taskHit.get("titleHighlights").get(0).get("start").asInt();
        int tEnd = taskHit.get("titleHighlights").get(0).get("end").asInt();
        assertThat(taskHit.get("title").asString().substring(tStart, tEnd)).isEqualToIgnoringCase("phoenix");
        assertThat(taskHit.get("snippet").asString()).doesNotContain("<mark>").doesNotContain("<");

        JsonNode issueHit = findGroup(recruitRes, "ISSUE").get("items").get(0);
        assertThat(issueHit.get("targetUrl").asString()).isEqualTo("/issues/" + issueR1);

        JsonNode fbHit = findGroup(recruitRes, "FEEDBACK").get("items").get(0);
        assertThat(fbHit.get("targetUrl").asString()).startsWith("/feedback?highlight=");
        assertThat(fbHit.get("snippetHighlights").size()).isGreaterThanOrEqualTo(1);

        JsonNode noteHit = findGroup(recruitRes, "NOTE").get("items").get(0);
        assertThat(noteHit.get("targetUrl").asString()).startsWith("/notes?highlight=");

        // --- MANAGER (manager1) ---
        JsonNode managerRes = performSearch(manager1Token, "phoenix");
        assertThat(groupIds(managerRes, "TASK")).containsExactly(taskR1);
        assertThat(groupIds(managerRes, "ISSUE")).containsExactlyInAnyOrder(issueR1, issueAssignedToM1);
        assertThat(groupIds(managerRes, "FEEDBACK")).containsExactlyInAnyOrder(fbM1ToR1, fbR1ToM1);
        // G9: manager sees recruit1 shared note + own private note, NOT recruit1 private, NOT recruit2 notes
        assertThat(groupIds(managerRes, "NOTE")).containsExactlyInAnyOrder(noteR1Shared, noteM1Private);
        assertThat(groupIds(managerRes, "NOTE")).doesNotContain(noteR1Private, noteR2Private, noteR2Shared, noteAdminPrivate);

        // --- ADMIN ---
        JsonNode adminRes = performSearch(adminToken, "phoenix");
        assertThat(groupIds(adminRes, "TASK")).containsExactlyInAnyOrder(taskR1, taskR2);
        assertThat(groupIds(adminRes, "ISSUE")).containsExactlyInAnyOrder(issueR1, issueR2, issueAssignedToM1);
        assertThat(groupIds(adminRes, "FEEDBACK")).containsExactlyInAnyOrder(fbM1ToR1, fbR1ToM1, fbM2ToR2);
        // G9: admin sees all shared notes + own private note, NEVER another user's private note
        assertThat(groupIds(adminRes, "NOTE")).containsExactlyInAnyOrder(noteR1Shared, noteR2Shared, noteAdminPrivate);
        assertThat(groupIds(adminRes, "NOTE")).doesNotContain(noteR1Private, noteR2Private, noteM1Private);
    }

    @Test
    void filtersByTypesDateRangeLimitPerTypeAndEscapesLikeWildcards() throws Exception {
        String recruitToken = accessToken(mockMvc, RECRUIT);
        long recruitId = userIdByEmail(RECRUIT);

        LocalDateTime may1 = LocalDateTime.of(2026, 5, 1, 9, 0);
        LocalDateTime may10 = LocalDateTime.of(2026, 5, 10, 12, 0);
        LocalDateTime may20 = LocalDateTime.of(2026, 5, 20, 15, 0);

        long t1 = insertTask(recruitId, recruitId, "Deploy alpha 1", "Desc 1", may1);
        long t2 = insertTask(recruitId, recruitId, "Deploy alpha 2", "Desc 2", may10);
        long t3 = insertTask(recruitId, recruitId, "Deploy alpha 3", "Desc 3", may20);

        long n1 = insertNote(recruitId, LocalDate.of(2026, 5, 1), "Deploy alpha note 1", "Body", false, may1);
        long n2 = insertNote(recruitId, LocalDate.of(2026, 5, 10), "Deploy alpha note 2", "Body", false, may10);

        // Type filter + deduplication + limitPerType
        String body = mockMvc.perform(get("/api/v1/search")
                        .param("q", "  deploy alpha  ")
                        .param("types", "TASK", "TASK", "NOTE")
                        .param("limitPerType", "2")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        JsonNode res = read(body);
        assertThat(res.get("query").asString()).isEqualTo("deploy alpha");
        assertThat(res.get("groups").size()).isEqualTo(2);
        assertThat(res.get("groups").get(0).get("type").asString()).isEqualTo("TASK");
        assertThat(res.get("groups").get(0).get("totalCount").asLong()).isEqualTo(3L);
        assertThat(res.get("groups").get(0).get("items").size()).isEqualTo(2);
        assertThat(res.get("groups").get(1).get("type").asString()).isEqualTo("NOTE");
        assertThat(res.get("groups").get(1).get("totalCount").asLong()).isEqualTo(2L);
        assertThat(res.get("totalMatches").asLong()).isEqualTo(5L);

        // Date range filter (from=2026-05-05, to=2026-05-15 -> only may10 task and note)
        String dateBody = mockMvc.perform(get("/api/v1/search")
                        .param("q", "deploy alpha")
                        .param("from", "2026-05-05")
                        .param("to", "2026-05-15")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        JsonNode dateRes = read(dateBody);
        assertThat(dateRes.get("from").asString()).isEqualTo("2026-05-05");
        assertThat(dateRes.get("to").asString()).isEqualTo("2026-05-15");
        assertThat(groupIds(dateRes, "TASK")).containsExactly(t2);
        assertThat(groupIds(dateRes, "NOTE")).containsExactly(n2);
        assertThat(groupIds(dateRes, "TASK")).doesNotContain(t1, t3);
        assertThat(groupIds(dateRes, "NOTE")).doesNotContain(n1);

        // LIKE wildcard escaping: literal "100%_\\x" must not match "100ZZ\\x"
        long literalTask = insertTask(recruitId, recruitId, "Check 100%_\\x rate", null, may10);
        long decoyTask = insertTask(recruitId, recruitId, "Check 100ZZ\\x rate", null, may10);

        String escBody = mockMvc.perform(get("/api/v1/search")
                        .param("q", "100%_\\x")
                        .param("types", "TASK")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        JsonNode escRes = read(escBody);
        assertThat(groupIds(escRes, "TASK")).containsExactly(literalTask);
        assertThat(groupIds(escRes, "TASK")).doesNotContain(decoyTask);
    }

    @Test
    void anonymousFeedbackNeverLeaksToManagersOrAdminsWhenColumnExists() throws Exception {
        String adminToken = accessToken(mockMvc, ADMIN);
        String managerToken = accessToken(mockMvc, MANAGER);
        String recruitToken = accessToken(mockMvc, RECRUIT);

        long managerId = userIdByEmail(MANAGER);
        long recruitId = userIdByEmail(RECRUIT);
        LocalDateTime ts = LocalDateTime.of(2026, 5, 16, 12, 0);

        jdbcTemplate.execute("ALTER TABLE feedback ADD COLUMN is_anonymous BOOLEAN DEFAULT FALSE NOT NULL");
        try {
            long anonFb = insertFeedback(recruitId, managerId, "RECRUIT_TO_MANAGER", 2, "Stealth anonymous concern", ts);
            jdbcTemplate.update("UPDATE feedback SET is_anonymous = TRUE WHERE id = ?", anonFb);
            long normalFb = insertFeedback(recruitId, managerId, "RECRUIT_TO_MANAGER", 5, "Stealth public praise", ts);

            // Recruit (author) can see both own anonymous and non-anonymous feedback
            JsonNode recruitRes = performSearch(recruitToken, "stealth");
            assertThat(groupIds(recruitRes, "FEEDBACK")).containsExactlyInAnyOrder(anonFb, normalFb);

            // Manager (recipient, non-author) must NOT see anonymous feedback
            JsonNode managerRes = performSearch(managerToken, "stealth");
            assertThat(groupIds(managerRes, "FEEDBACK")).containsExactly(normalFb);

            // Admin must NOT see anonymous feedback
            JsonNode adminRes = performSearch(adminToken, "stealth");
            assertThat(groupIds(adminRes, "FEEDBACK")).containsExactly(normalFb);
        } finally {
            jdbcTemplate.update("DELETE FROM feedback");
            jdbcTemplate.execute("ALTER TABLE feedback DROP COLUMN is_anonymous");
        }
    }

    private JsonNode performSearch(String token, String q) throws Exception {
        String body = mockMvc.perform(get("/api/v1/search")
                        .param("q", q)
                        .header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return read(body);
    }

    private static JsonNode findGroup(JsonNode response, String type) {
        for (JsonNode group : response.get("groups")) {
            if (type.equals(group.get("type").asString())) {
                return group;
            }
        }
        throw new AssertionError("Group not found: " + type);
    }

    private static List<Long> groupIds(JsonNode response, String type) {
        JsonNode items = findGroup(response, type).get("items");
        return items.valueStream().map(n -> n.get("id").asLong()).toList();
    }

    private long userIdByEmail(String email) {
        Long id = jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
        assertThat(id).isNotNull();
        return id;
    }

    private long createUserAsAdmin(String adminToken, String email, String fullName, String role, Long managerId)
            throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("email", email);
        payload.put("fullName", fullName);
        payload.put("role", role);
        payload.put("temporaryPassword", DEV_PASSWORD);
        if (managerId != null) {
            payload.put("managerId", managerId);
        }
        String body = mockMvc.perform(post("/api/v1/users")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(payload)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return read(body).get("id").asLong();
    }

    private long insertTask(long recruitId, long createdBy, String title, String description, LocalDateTime createdAt) {
        Timestamp ts = Timestamp.valueOf(createdAt);
        jdbcTemplate.update(
                "INSERT INTO tasks (recruit_id, created_by, title, description, category, status, created_at, updated_at)"
                        + " VALUES (?, ?, ?, ?, 'ACCESS_SETUP', 'TODO', ?, ?)",
                recruitId,
                createdBy,
                title,
                description,
                ts,
                ts);
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM tasks", Long.class);
    }

    private long insertIssue(long reporterId, Long assigneeId, String title, String description, LocalDateTime createdAt) {
        Timestamp ts = Timestamp.valueOf(createdAt);
        jdbcTemplate.update(
                "INSERT INTO issues (reporter_id, assignee_id, title, description, priority, status, created_at, updated_at)"
                        + " VALUES (?, ?, ?, ?, 'HIGH', 'OPEN', ?, ?)",
                reporterId,
                assigneeId,
                title,
                description,
                ts,
                ts);
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM issues", Long.class);
    }

    private long insertFeedback(
            long authorId, long recipientId, String direction, Integer rating, String body, LocalDateTime createdAt) {
        Timestamp ts = Timestamp.valueOf(createdAt);
        jdbcTemplate.update(
                "INSERT INTO feedback (author_id, recipient_id, direction, rating, body, created_at)"
                        + " VALUES (?, ?, ?, ?, ?, ?)",
                authorId,
                recipientId,
                direction,
                rating,
                body,
                ts);
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM feedback", Long.class);
    }

    private long insertNote(
            long authorId, LocalDate entryDate, String title, String body, boolean isPrivate, LocalDateTime createdAt) {
        Timestamp ts = Timestamp.valueOf(createdAt);
        jdbcTemplate.update(
                "INSERT INTO notes (author_id, entry_date, title, body, is_private, created_at, updated_at)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?)",
                authorId,
                Date.valueOf(entryDate),
                title,
                body,
                isPrivate,
                ts,
                ts);
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM notes", Long.class);
    }
}
