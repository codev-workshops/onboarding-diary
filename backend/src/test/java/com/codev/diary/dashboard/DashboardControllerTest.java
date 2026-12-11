package com.codev.diary.dashboard;

import static com.codev.diary.support.AuthTestSupport.ADMIN;
import static com.codev.diary.support.AuthTestSupport.DEV_PASSWORD;
import static com.codev.diary.support.AuthTestSupport.MANAGER;
import static com.codev.diary.support.AuthTestSupport.RECRUIT;
import static com.codev.diary.support.AuthTestSupport.accessToken;
import static com.codev.diary.support.AuthTestSupport.bearer;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Date;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@Sql(scripts = "/sql/dashboard-test-schema.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_CLASS)
class DashboardControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private Long adminId;
    private Long managerId;
    private Long recruitId;
    private Long otherManagerId;
    private Long otherRecruitId;
    private Long unassignedRecruitId;
    private Long soloManagerId;
    private long expectedActiveRecruits;
    private long expectedActiveManagers;

    @BeforeEach
    void setUpData() {
        cleanTestData();

        adminId = jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, ADMIN);
        managerId = jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, MANAGER);
        recruitId = jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, RECRUIT);

        String hash = passwordEncoder.encode(DEV_PASSWORD);
        otherManagerId = insertUser("manager2@dash-test.local", hash, "Other Manager", "MANAGER", null, null, true);
        soloManagerId = insertUser("solo-manager@dash-test.local", hash, "Solo Manager", "MANAGER", null, null, true);
        otherRecruitId = insertUser(
                "recruit2@dash-test.local",
                hash,
                "Alex Other",
                "RECRUIT",
                otherManagerId,
                LocalDate.of(2026, 2, 1),
                true);
        unassignedRecruitId = insertUser(
                "recruit3@dash-test.local", hash, "Zoe Unassigned", "RECRUIT", null, null, false);

        expectedActiveRecruits = jdbc.queryForObject(
                "SELECT COUNT(*) FROM users WHERE role = 'RECRUIT' AND active = TRUE", Long.class);
        expectedActiveManagers = jdbc.queryForObject(
                "SELECT COUNT(*) FROM users WHERE role = 'MANAGER' AND active = TRUE", Long.class);

        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        LocalDate yesterday = today.minusDays(1);
        LocalDate tomorrow = today.plusDays(1);

        // Tasks for seed recruit (under managerId): 1 TODO (overdue), 1 IN_PROGRESS (not overdue), 1 BLOCKED (overdue), 1 DONE (past due -> NOT overdue)
        insertTask(recruitId, managerId, "Orient", "ORIENTATION", "TODO", yesterday);
        insertTask(recruitId, recruitId, "Train", "TRAINING", "IN_PROGRESS", tomorrow);
        insertTask(recruitId, managerId, "Access", "ACCESS_SETUP", "BLOCKED", yesterday);
        insertTask(recruitId, recruitId, "Done task", "DOCUMENTATION", "DONE", yesterday);

        // Tasks for otherRecruit (under otherManagerId): 1 DONE, 1 TODO (not overdue)
        insertTask(otherRecruitId, otherManagerId, "Other done", "PROJECT", "DONE", yesterday);
        insertTask(otherRecruitId, otherRecruitId, "Other todo", "OTHER", "TODO", tomorrow);

        // Issues: 2 open for recruitId (OPEN, IN_PROGRESS), 1 RESOLVED (not open), 1 OPEN for otherRecruitId
        insertIssue(recruitId, managerId, "Issue 1", "HIGH", "OPEN");
        insertIssue(recruitId, managerId, "Issue 2", "MEDIUM", "IN_PROGRESS");
        insertIssue(recruitId, managerId, "Issue 3", "LOW", "RESOLVED");
        insertIssue(otherRecruitId, otherManagerId, "Other Issue", "HIGH", "OPEN");

        // Feedback: 1 manager->recruit, 1 recruit->manager, 1 otherManager->otherRecruit
        insertFeedback(managerId, recruitId, "MANAGER_TO_RECRUIT", 5, "Great progress");
        insertFeedback(recruitId, managerId, "RECRUIT_TO_MANAGER", 4, "Helpful");
        insertFeedback(otherManagerId, otherRecruitId, "MANAGER_TO_RECRUIT", 3, "Keep going");

        // Notes:
        // recruitId: 1 private, 1 shared
        insertNote(recruitId, "Recruit private", true);
        insertNote(recruitId, "Recruit shared", false);
        // managerId: 1 private
        insertNote(managerId, "Manager private", true);
        // otherRecruitId: 1 private, 1 shared
        insertNote(otherRecruitId, "Other private", true);
        insertNote(otherRecruitId, "Other shared", false);
        // adminId: 1 private
        insertNote(adminId, "Admin private", true);
    }

    @AfterEach
    void tearDownData() {
        cleanTestData();
    }

    @Test
    void unauthenticatedRequestsReturn401() throws Exception {
        mockMvc.perform(get("/api/v1/dashboard/summary")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/dashboard/recruits")).andExpect(status().isUnauthorized());
    }

    @Test
    void recruitGetsOwnSummaryAndForbiddenOnRecruitsEndpoint() throws Exception {
        String token = accessToken(mockMvc, RECRUIT);

        mockMvc.perform(get("/api/v1/dashboard/summary").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("RECRUIT"))
                .andExpect(jsonPath("$.tasksByStatus.todo").value(1))
                .andExpect(jsonPath("$.tasksByStatus.inProgress").value(1))
                .andExpect(jsonPath("$.tasksByStatus.blocked").value(1))
                .andExpect(jsonPath("$.tasksByStatus.done").value(1))
                .andExpect(jsonPath("$.tasksByStatus.total").value(4))
                .andExpect(jsonPath("$.overdueTasks").value(2))
                .andExpect(jsonPath("$.openIssues").value(2))
                .andExpect(jsonPath("$.feedbackCount").value(2))
                .andExpect(jsonPath("$.notesCount").value(2))
                .andExpect(jsonPath("$.activeRecruits").value(nullValue()))
                .andExpect(jsonPath("$.activeManagers").value(nullValue()));

        mockMvc.perform(get("/api/v1/dashboard/recruits").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isForbidden());
    }

    @Test
    void managerGetsTeamSummaryAndTeamRecruits() throws Exception {
        String token = accessToken(mockMvc, MANAGER);

        mockMvc.perform(get("/api/v1/dashboard/summary").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("MANAGER"))
                .andExpect(jsonPath("$.tasksByStatus.todo").value(1))
                .andExpect(jsonPath("$.tasksByStatus.inProgress").value(1))
                .andExpect(jsonPath("$.tasksByStatus.blocked").value(1))
                .andExpect(jsonPath("$.tasksByStatus.done").value(1))
                .andExpect(jsonPath("$.tasksByStatus.total").value(4))
                .andExpect(jsonPath("$.overdueTasks").value(2))
                .andExpect(jsonPath("$.openIssues").value(2))
                .andExpect(jsonPath("$.feedbackCount").value(2))
                // Manager's own private note + recruit's shared note (NOT recruit's private note)
                .andExpect(jsonPath("$.notesCount").value(2))
                .andExpect(jsonPath("$.activeRecruits").value(1))
                .andExpect(jsonPath("$.activeManagers").value(nullValue()));

        mockMvc.perform(get("/api/v1/dashboard/recruits").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].recruitId").value(recruitId))
                .andExpect(jsonPath("$.items[0].fullName").value("Riley Recruit"))
                .andExpect(jsonPath("$.items[0].managerId").value(managerId))
                .andExpect(jsonPath("$.items[0].managerName").value("Morgan Manager"))
                .andExpect(jsonPath("$.items[0].tasksDone").value(1))
                .andExpect(jsonPath("$.items[0].tasksTotal").value(4))
                .andExpect(jsonPath("$.items[0].completionPercent").value(25.0))
                .andExpect(jsonPath("$.items[0].overdueTasks").value(2))
                .andExpect(jsonPath("$.items[0].openIssues").value(2));
    }

    @Test
    void managerWithoutRecruitsGetsZeroCountsAndEmptyRecruitsList() throws Exception {
        String token = accessToken(mockMvc, "solo-manager@dash-test.local");

        mockMvc.perform(get("/api/v1/dashboard/summary").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("MANAGER"))
                .andExpect(jsonPath("$.tasksByStatus.total").value(0))
                .andExpect(jsonPath("$.overdueTasks").value(0))
                .andExpect(jsonPath("$.openIssues").value(0))
                .andExpect(jsonPath("$.feedbackCount").value(0))
                .andExpect(jsonPath("$.notesCount").value(0))
                .andExpect(jsonPath("$.activeRecruits").value(0))
                .andExpect(jsonPath("$.activeManagers").value(nullValue()));

        mockMvc.perform(get("/api/v1/dashboard/recruits").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(0)));
    }

    @Test
    void adminGetsOrgWideSummaryAndAllRecruits() throws Exception {
        String token = accessToken(mockMvc, ADMIN);

        mockMvc.perform(get("/api/v1/dashboard/summary").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ADMIN"))
                .andExpect(jsonPath("$.tasksByStatus.todo").value(2))
                .andExpect(jsonPath("$.tasksByStatus.inProgress").value(1))
                .andExpect(jsonPath("$.tasksByStatus.blocked").value(1))
                .andExpect(jsonPath("$.tasksByStatus.done").value(2))
                .andExpect(jsonPath("$.tasksByStatus.total").value(6))
                .andExpect(jsonPath("$.overdueTasks").value(2))
                .andExpect(jsonPath("$.openIssues").value(3))
                .andExpect(jsonPath("$.feedbackCount").value(3))
                // Admin's own private note (1) + all shared notes (2) = 3; other users' private notes excluded
                .andExpect(jsonPath("$.notesCount").value(3))
                .andExpect(jsonPath("$.activeRecruits").value(expectedActiveRecruits))
                .andExpect(jsonPath("$.activeManagers").value(expectedActiveManagers));

        mockMvc.perform(get("/api/v1/dashboard/recruits").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isOk())
                // Ordered by full_name ASC: Alex Other, Riley Recruit, Zoe Unassigned
                .andExpect(jsonPath("$.items[?(@.recruitId == " + otherRecruitId + ")].completionPercent")
                        .value(org.hamcrest.Matchers.contains(50.0)))
                .andExpect(jsonPath("$.items[?(@.recruitId == " + unassignedRecruitId + ")].completionPercent")
                        .value(org.hamcrest.Matchers.contains(0.0)))
                .andExpect(jsonPath("$.items[?(@.recruitId == " + unassignedRecruitId + ")].managerId")
                        .value(org.hamcrest.Matchers.contains(nullValue())))
                .andExpect(jsonPath("$.items[?(@.recruitId == " + unassignedRecruitId + ")].active")
                        .value(org.hamcrest.Matchers.contains(false)));
    }

    private void cleanTestData() {
        jdbc.update("DELETE FROM notes");
        jdbc.update("DELETE FROM feedback");
        jdbc.update("DELETE FROM issues");
        jdbc.update("DELETE FROM tasks");
        jdbc.update("UPDATE users SET manager_id = NULL WHERE email LIKE '%@dash-test.local'");
        jdbc.update("DELETE FROM users WHERE email LIKE '%@dash-test.local'");
    }

    private Long insertUser(
            String email,
            String passwordHash,
            String fullName,
            String role,
            Long managerId,
            LocalDate startDate,
            boolean active) {
        jdbc.update(
                """
                INSERT INTO users (email, password_hash, full_name, role, manager_id, start_date, active, must_change_password)
                VALUES (?, ?, ?, ?, ?, ?, ?, FALSE)
                """,
                email,
                passwordHash,
                fullName,
                role,
                managerId,
                startDate != null ? Date.valueOf(startDate) : null,
                active);
        return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }

    private void insertTask(
            Long recruitId, Long createdBy, String title, String category, String status, LocalDate dueDate) {
        jdbc.update(
                "INSERT INTO tasks (recruit_id, created_by, title, category, status, due_date) VALUES (?, ?, ?, ?, ?, ?)",
                recruitId,
                createdBy,
                title,
                category,
                status,
                dueDate != null ? Date.valueOf(dueDate) : null);
    }

    private void insertIssue(Long reporterId, Long assigneeId, String title, String priority, String status) {
        jdbc.update(
                "INSERT INTO issues (reporter_id, assignee_id, title, description, priority, status) VALUES (?, ?, ?, 'desc', ?, ?)",
                reporterId,
                assigneeId,
                title,
                priority,
                status);
    }

    private void insertFeedback(Long authorId, Long recipientId, String direction, Integer rating, String body) {
        jdbc.update(
                "INSERT INTO feedback (author_id, recipient_id, direction, rating, body) VALUES (?, ?, ?, ?, ?)",
                authorId,
                recipientId,
                direction,
                rating,
                body);
    }

    private void insertNote(Long authorId, String title, boolean isPrivate) {
        jdbc.update(
                "INSERT INTO notes (author_id, entry_date, title, body, is_private) VALUES (?, CURRENT_DATE, ?, 'body', ?)",
                authorId,
                title,
                isPrivate);
    }
}
