package com.codev.diary.reports;

import static com.codev.diary.support.AuthTestSupport.ADMIN;
import static com.codev.diary.support.AuthTestSupport.DEV_PASSWORD;
import static com.codev.diary.support.AuthTestSupport.MANAGER;
import static com.codev.diary.support.AuthTestSupport.RECRUIT;
import static com.codev.diary.support.AuthTestSupport.accessToken;
import static com.codev.diary.support.AuthTestSupport.bearer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@Sql(scripts = "/sql/dashboard-test-schema.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_CLASS)
class ReportControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private Long managerId;
    private Long recruitId;
    private Long otherManagerId;
    private Long otherRecruitId;
    private Long formulaRecruitId;

    @BeforeEach
    void setUpData() {
        cleanTestData();

        managerId = jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, MANAGER);
        recruitId = jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, RECRUIT);

        String hash = passwordEncoder.encode(DEV_PASSWORD);
        otherManagerId = insertUser("manager2@report-test.local", hash, "Other Manager", "MANAGER", null, null, true);
        otherRecruitId = insertUser(
                "recruit2@report-test.local",
                hash,
                "Alex Other",
                "RECRUIT",
                otherManagerId,
                LocalDate.of(2026, 1, 10),
                true);
        formulaRecruitId = insertUser(
                "formula@report-test.local",
                hash,
                "=CMD(\"calc\"), Jr.",
                "RECRUIT",
                otherManagerId,
                null,
                true);

        Instant now = Instant.now();
        Instant oneDayAgo = now.minus(1, ChronoUnit.DAYS);
        Instant fiveDaysAgo = now.minus(5, ChronoUnit.DAYS);
        Instant tenDaysAgo = now.minus(10, ChronoUnit.DAYS);
        LocalDate yesterday = LocalDate.now(ZoneOffset.UTC).minusDays(1);
        LocalDate tomorrow = LocalDate.now(ZoneOffset.UTC).plusDays(1);

        // Tasks for seed recruit (team of managerId)
        insertTask(recruitId, managerId, "T1", "ORIENTATION", "DONE", yesterday, oneDayAgo);
        insertTask(recruitId, managerId, "T2", "ORIENTATION", "TODO", yesterday, fiveDaysAgo);
        insertTask(recruitId, recruitId, "T3", "TRAINING", "IN_PROGRESS", tomorrow, tenDaysAgo);

        // Tasks for otherRecruit (team of otherManagerId)
        insertTask(otherRecruitId, otherManagerId, "T4", "PROJECT", "DONE", yesterday, oneDayAgo);

        // Issues for seed recruit: 1 HIGH (1d -> 0-2d), 1 MEDIUM (5d -> 3-7d), 1 LOW (10d -> 8+d), 1 CLOSED (excluded)
        insertIssue(recruitId, managerId, "I1", "HIGH", "OPEN", oneDayAgo);
        insertIssue(recruitId, managerId, "I2", "MEDIUM", "IN_PROGRESS", fiveDaysAgo);
        insertIssue(recruitId, managerId, "I3", "LOW", "OPEN", tenDaysAgo);
        insertIssue(recruitId, managerId, "I4", "HIGH", "CLOSED", oneDayAgo);

        // Issue for otherRecruit: 1 HIGH (10d -> 8+d)
        insertIssue(otherRecruitId, otherManagerId, "I5", "HIGH", "OPEN", tenDaysAgo);

        // Feedback received by seed recruit: ratings 5, 4, null -> count=3, rated=2, avg=4.5
        insertFeedback(managerId, recruitId, "MANAGER_TO_RECRUIT", 5, "Great", oneDayAgo);
        insertFeedback(managerId, recruitId, "MANAGER_TO_RECRUIT", 4, "Good", fiveDaysAgo);
        insertFeedback(managerId, recruitId, "MANAGER_TO_RECRUIT", null, "Note only", tenDaysAgo);
        // Feedback received by otherRecruit: rating 2 -> count=1, rated=1, avg=2.0
        insertFeedback(otherManagerId, otherRecruitId, "MANAGER_TO_RECRUIT", 2, "Needs work", oneDayAgo);
    }

    @AfterEach
    void tearDownData() {
        cleanTestData();
    }

    @Test
    void unauthenticatedAndRecruitAccessDeniedOnAllReports() throws Exception {
        String recruitToken = accessToken(mockMvc, RECRUIT);
        for (String path : new String[] {
            "/api/v1/reports/recruit-progress",
            "/api/v1/reports/tasks",
            "/api/v1/reports/issues",
            "/api/v1/reports/feedback"
        }) {
            mockMvc.perform(get(path)).andExpect(status().isUnauthorized());
            mockMvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void invalidDateRangeAndOutOfScopeRecruitReturn400And404() throws Exception {
        String managerToken = accessToken(mockMvc, MANAGER);
        String adminToken = accessToken(mockMvc, ADMIN);

        // from > to -> 400 problem+json
        mockMvc.perform(get("/api/v1/reports/tasks")
                        .param("from", "2026-05-10")
                        .param("to", "2026-05-01")
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors[0].field").value("from"));

        // Manager requesting another manager's recruit -> 404 (G17)
        mockMvc.perform(get("/api/v1/reports/recruit-progress")
                        .param("recruitId", String.valueOf(otherRecruitId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isNotFound());

        // Admin requesting non-existent recruit -> 404
        mockMvc.perform(get("/api/v1/reports/feedback")
                        .param("recruitId", "999999")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isNotFound());

        // Admin passing a MANAGER id as recruitId -> 404
        mockMvc.perform(get("/api/v1/reports/issues")
                        .param("recruitId", String.valueOf(managerId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isNotFound());
    }

    @Test
    void recruitProgressReportJsonAndDateAndRecruitFilters() throws Exception {
        String managerToken = accessToken(mockMvc, MANAGER);
        String adminToken = accessToken(mockMvc, ADMIN);

        // Manager sees only own team recruit
        mockMvc.perform(get("/api/v1/reports/recruit-progress")
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].recruitId").value(recruitId))
                .andExpect(jsonPath("$.items[0].tasksDone").value(1))
                .andExpect(jsonPath("$.items[0].tasksTotal").value(3))
                .andExpect(jsonPath("$.items[0].completionPercent").value(33.3))
                .andExpect(jsonPath("$.items[0].overdueTasks").value(1))
                .andExpect(jsonPath("$.items[0].openIssues").value(3));

        // Date filter [today-2d, today] narrows to 1 task (1 DONE) and 1 open issue
        LocalDate from = LocalDate.now(ZoneOffset.UTC).minusDays(2);
        LocalDate to = LocalDate.now(ZoneOffset.UTC);
        mockMvc.perform(get("/api/v1/reports/recruit-progress")
                        .param("from", from.toString())
                        .param("to", to.toString())
                        .param("recruitId", String.valueOf(recruitId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.from").value(from.toString()))
                .andExpect(jsonPath("$.to").value(to.toString()))
                .andExpect(jsonPath("$.recruitId").value(recruitId))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].tasksDone").value(1))
                .andExpect(jsonPath("$.items[0].tasksTotal").value(1))
                .andExpect(jsonPath("$.items[0].completionPercent").value(100.0))
                .andExpect(jsonPath("$.items[0].openIssues").value(1));
    }

    @Test
    void tasksReportJsonAndScope() throws Exception {
        String managerToken = accessToken(mockMvc, MANAGER);
        String adminToken = accessToken(mockMvc, ADMIN);

        // Manager sees 3 tasks across ORIENTATION(DONE, TODO) and TRAINING(IN_PROGRESS)
        mockMvc.perform(get("/api/v1/reports/tasks").header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalTasks").value(3))
                .andExpect(jsonPath("$.items", hasSize(3)))
                .andExpect(jsonPath("$.items[0].category").value("ORIENTATION"))
                .andExpect(jsonPath("$.items[0].status").value("DONE"))
                .andExpect(jsonPath("$.items[0].count").value(1));

        // Admin sees all 4 tasks including PROJECT/DONE
        mockMvc.perform(get("/api/v1/reports/tasks").header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalTasks").value(4))
                .andExpect(jsonPath("$.items", hasSize(4)));
    }

    @Test
    void issuesAgingReportBucketsAndPriorities() throws Exception {
        String managerToken = accessToken(mockMvc, MANAGER);
        String adminToken = accessToken(mockMvc, ADMIN);

        // Manager: 3 open issues (0-2d HIGH=1, 3-7d MEDIUM=1, 8+d LOW=1); CLOSED excluded
        mockMvc.perform(get("/api/v1/reports/issues").header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalOpenIssues").value(3))
                .andExpect(jsonPath("$.items", hasSize(9)))
                .andExpect(jsonPath("$.items[?(@.ageBucket=='0-2d' && @.priority=='HIGH')].count")
                        .value(contains(1)))
                .andExpect(jsonPath("$.items[?(@.ageBucket=='3-7d' && @.priority=='MEDIUM')].count")
                        .value(contains(1)))
                .andExpect(jsonPath("$.items[?(@.ageBucket=='8+d' && @.priority=='LOW')].count")
                        .value(contains(1)))
                .andExpect(jsonPath("$.items[?(@.ageBucket=='8+d' && @.priority=='HIGH')].count")
                        .value(contains(0)));

        // Admin sees all 4 open issues including 8+d HIGH=1 for otherRecruit
        mockMvc.perform(get("/api/v1/reports/issues").header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalOpenIssues").value(4))
                .andExpect(jsonPath("$.items[?(@.ageBucket=='8+d' && @.priority=='HIGH')].count")
                        .value(contains(1)));
    }

    @Test
    void feedbackReportCountsAndAverageRating() throws Exception {
        String managerToken = accessToken(mockMvc, MANAGER);
        String adminToken = accessToken(mockMvc, ADMIN);

        mockMvc.perform(get("/api/v1/reports/feedback").header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].recruitId").value(recruitId))
                .andExpect(jsonPath("$.items[0].feedbackCount").value(3))
                .andExpect(jsonPath("$.items[0].ratedFeedbackCount").value(2))
                .andExpect(jsonPath("$.items[0].averageRating").value(4.5))
                .andExpect(jsonPath("$.anonymousSummary.eligible").value(false))
                .andExpect(jsonPath("$.anonymousSummary.minCohortSize").value(3))
                .andExpect(jsonPath("$.anonymousSummary.cohortSize").value(1))
                .andExpect(jsonPath("$.anonymousSummary.feedbackCount").value(nullValue()))
                .andExpect(jsonPath("$.anonymousSummary.comments", hasSize(0)));

        // Formula recruit has no feedback -> averageRating is null; recruitId suppresses anonymousSummary (cohort=1)
        mockMvc.perform(get("/api/v1/reports/feedback")
                        .param("recruitId", String.valueOf(formulaRecruitId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].feedbackCount").value(0))
                .andExpect(jsonPath("$.items[0].ratedFeedbackCount").value(0))
                .andExpect(jsonPath("$.items[0].averageRating").value(nullValue()))
                .andExpect(jsonPath("$.anonymousSummary.eligible").value(false))
                .andExpect(jsonPath("$.anonymousSummary.minCohortSize").value(3))
                .andExpect(jsonPath("$.anonymousSummary.cohortSize").value(1))
                .andExpect(jsonPath("$.anonymousSummary.feedbackCount").value(nullValue()))
                .andExpect(jsonPath("$.anonymousSummary.comments", hasSize(0)));
    }

    @Test
    void feedbackReportIncludesKAnonymousSummaryAndExcludesAnonymousFromItemsAndCsv() throws Exception {
        String hash = passwordEncoder.encode(DEV_PASSWORD);
        // Add a 3rd active recruit to otherManagerId so otherManagerId's cohort size == 3
        Long thirdRecruitId = insertUser(
                "recruit3@report-test.local", hash, "Sam Third", "RECRUIT", otherManagerId, null, true);
        Instant oneDayAgo = Instant.now().minus(1, ChronoUnit.DAYS);
        insertAnonymousFeedback(otherRecruitId, otherManagerId, 5, "Secret anonymous praise", oneDayAgo);
        insertAnonymousFeedback(thirdRecruitId, otherManagerId, 3, "Secret anonymous critique", oneDayAgo);

        String otherManagerToken = accessToken(mockMvc, "manager2@report-test.local");

        // Manager with cohortSize=3 gets eligible anonymousSummary while per-recruit items exclude anonymous rows
        mockMvc.perform(get("/api/v1/reports/feedback")
                        .header(HttpHeaders.AUTHORIZATION, bearer(otherManagerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(3)))
                .andExpect(jsonPath("$.items[?(@.recruitId==" + otherRecruitId + ")].feedbackCount")
                        .value(contains(1)))
                .andExpect(jsonPath("$.items[?(@.recruitId==" + thirdRecruitId + ")].feedbackCount")
                        .value(contains(0)))
                .andExpect(jsonPath("$.anonymousSummary.eligible").value(true))
                .andExpect(jsonPath("$.anonymousSummary.minCohortSize").value(3))
                .andExpect(jsonPath("$.anonymousSummary.cohortSize").value(3))
                .andExpect(jsonPath("$.anonymousSummary.feedbackCount").value(2))
                .andExpect(jsonPath("$.anonymousSummary.ratedFeedbackCount").value(2))
                .andExpect(jsonPath("$.anonymousSummary.averageRating").value(4.0))
                .andExpect(jsonPath(
                        "$.anonymousSummary.comments",
                        containsInAnyOrder("Secret anonymous praise", "Secret anonymous critique")));

        // Filtering by single recruitId suppresses anonymousSummary even for cohortSize=3 manager
        mockMvc.perform(get("/api/v1/reports/feedback")
                        .param("recruitId", String.valueOf(otherRecruitId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(otherManagerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.anonymousSummary.eligible").value(false))
                .andExpect(jsonPath("$.anonymousSummary.cohortSize").value(1))
                .andExpect(jsonPath("$.anonymousSummary.comments", hasSize(0)));

        // CSV export never leaks anonymous comments or counts
        String csv = mockMvc.perform(get("/api/v1/reports/feedback")
                        .header(HttpHeaders.AUTHORIZATION, bearer(otherManagerToken))
                        .header(HttpHeaders.ACCEPT, "text/csv"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(csv)
                .doesNotContain("Secret anonymous praise")
                .doesNotContain("Secret anonymous critique")
                .contains(",Sam Third,recruit3@report-test.local,0,0,\r\n");
    }

    @Test
    void csvExportReturnsTextCsvWithHeaderAndEscapedValues() throws Exception {
        String adminToken = accessToken(mockMvc, ADMIN);

        // Recruit progress CSV: verify formula neutralization + RFC 4180 quoting on `=CMD("calc"), Jr.`
        String progressCsv = mockMvc.perform(get("/api/v1/reports/recruit-progress")
                        .param("recruitId", String.valueOf(formulaRecruitId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .header(HttpHeaders.ACCEPT, "text/csv"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/csv"))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"recruit-progress.csv\""))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(progressCsv)
                .startsWith(
                        "recruitId,fullName,email,managerName,startDate,active,tasksDone,tasksTotal,completionPercent,overdueTasks,openIssues\r\n");
        assertThat(progressCsv).contains("\"'=CMD(\"\"calc\"\"), Jr.\"");

        // Tasks CSV
        String tasksCsv = mockMvc.perform(get("/api/v1/reports/tasks")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .header(HttpHeaders.ACCEPT, "text/csv, application/json;q=0.5"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/csv"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(tasksCsv).startsWith("category,status,count\r\n").contains("ORIENTATION,DONE,1\r\n");

        // Issues CSV
        String issuesCsv = mockMvc.perform(get("/api/v1/reports/issues")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .header(HttpHeaders.ACCEPT, "text/csv"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/csv"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(issuesCsv).startsWith("ageBucket,priority,count\r\n").contains("0-2d,HIGH,1\r\n");

        // Feedback CSV
        String feedbackCsv = mockMvc.perform(get("/api/v1/reports/feedback")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .header(HttpHeaders.ACCEPT, "text/csv"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/csv"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(feedbackCsv)
                .startsWith("recruitId,fullName,email,feedbackCount,ratedFeedbackCount,averageRating\r\n")
                .contains(",Riley Recruit,recruit@onboarding.local,3,2,4.5\r\n");
    }

    private void cleanTestData() {
        jdbc.update("DELETE FROM notes");
        jdbc.update("DELETE FROM feedback");
        jdbc.update("DELETE FROM issues");
        jdbc.update("DELETE FROM tasks");
        jdbc.update("UPDATE users SET manager_id = NULL WHERE email LIKE '%@report-test.local'");
        jdbc.update("DELETE FROM users WHERE email LIKE '%@report-test.local'");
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
            Long recruitId,
            Long createdBy,
            String title,
            String category,
            String status,
            LocalDate dueDate,
            Instant createdAt) {
        LocalDateTime utcTime = LocalDateTime.ofInstant(createdAt, ZoneOffset.UTC);
        jdbc.update(
                "INSERT INTO tasks (recruit_id, created_by, title, category, status, due_date, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                recruitId,
                createdBy,
                title,
                category,
                status,
                dueDate != null ? Date.valueOf(dueDate) : null,
                utcTime,
                utcTime);
    }

    private void insertIssue(
            Long reporterId, Long assigneeId, String title, String priority, String status, Instant createdAt) {
        LocalDateTime utcTime = LocalDateTime.ofInstant(createdAt, ZoneOffset.UTC);
        jdbc.update(
                "INSERT INTO issues (reporter_id, assignee_id, title, description, priority, status, created_at, updated_at) VALUES (?, ?, ?, 'desc', ?, ?, ?, ?)",
                reporterId,
                assigneeId,
                title,
                priority,
                status,
                utcTime,
                utcTime);
    }

    private void insertFeedback(
            Long authorId, Long recipientId, String direction, Integer rating, String body, Instant createdAt) {
        LocalDateTime utcTime = LocalDateTime.ofInstant(createdAt, ZoneOffset.UTC);
        jdbc.update(
                "INSERT INTO feedback (author_id, recipient_id, direction, rating, body, created_at) VALUES (?, ?, ?, ?, ?, ?)",
                authorId,
                recipientId,
                direction,
                rating,
                body,
                utcTime);
    }

    private void insertAnonymousFeedback(
            Long authorId, Long recipientId, Integer rating, String body, Instant createdAt) {
        LocalDateTime utcTime = LocalDateTime.ofInstant(createdAt, ZoneOffset.UTC);
        jdbc.update(
                "INSERT INTO feedback (author_id, recipient_id, direction, rating, body, is_anonymous, created_at) "
                        + "VALUES (?, ?, 'RECRUIT_TO_MANAGER', ?, ?, TRUE, ?)",
                authorId,
                recipientId,
                rating,
                body,
                utcTime);
    }
}
