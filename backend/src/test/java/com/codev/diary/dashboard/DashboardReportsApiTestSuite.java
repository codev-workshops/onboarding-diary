package com.codev.diary.dashboard;

import static com.codev.diary.support.AuthTestSupport.ADMIN;
import static com.codev.diary.support.AuthTestSupport.DEV_PASSWORD;
import static com.codev.diary.support.AuthTestSupport.accessToken;
import static com.codev.diary.support.AuthTestSupport.bearer;
import static com.codev.diary.support.AuthTestSupport.json;
import static com.codev.diary.support.AuthTestSupport.read;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * End-to-end MockMvc integration tests for dashboard and report endpoints (TC-DASH-001..003,
 * TC-RPT-001..004) backed by real Flyway tables and data created through the REST APIs.
 */
@SpringBootTest
@AutoConfigureMockMvc
class DashboardReportsApiTestSuite {

    private static final String TEST_DOMAIN = "@dash-e2e.local";
    private static final String TEAM_MANAGER_EMAIL = "manager1" + TEST_DOMAIN;
    private static final String TEAM_RECRUIT_EMAIL = "recruit1" + TEST_DOMAIN;
    private static final String OTHER_MANAGER_EMAIL = "manager2" + TEST_DOMAIN;
    private static final String OTHER_RECRUIT_EMAIL = "recruit2" + TEST_DOMAIN;
    private static final String UNASSIGNED_RECRUIT_EMAIL = "unassigned" + TEST_DOMAIN;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    private String adminToken;
    private String managerToken;
    private String recruitToken;
    private String otherManagerToken;
    private String otherRecruitToken;

    private Long managerId;
    private Long recruitId;
    private Long otherManagerId;
    private Long otherRecruitId;
    private Long unassignedRecruitId;
    private long expectedActiveRecruits;
    private long expectedActiveManagers;

    @BeforeEach
    void setUpViaApi() throws Exception {
        cleanTestData();

        adminToken = accessToken(mockMvc, ADMIN);

        managerId = createUser(TEAM_MANAGER_EMAIL, "Taylor TeamManager", "MANAGER", null, null);
        recruitId = createUser(
                TEAM_RECRUIT_EMAIL, "Jordan TeamRecruit", "RECRUIT", managerId, LocalDate.of(2026, 1, 15));
        otherManagerId = createUser(OTHER_MANAGER_EMAIL, "Casey OtherManager", "MANAGER", null, null);
        otherRecruitId = createUser(
                OTHER_RECRUIT_EMAIL, "Alex Beta", "RECRUIT", otherManagerId, LocalDate.of(2026, 2, 1));
        unassignedRecruitId = createUser(UNASSIGNED_RECRUIT_EMAIL, "Zoe Unassigned", "RECRUIT", null, null);

        managerToken = accessToken(mockMvc, TEAM_MANAGER_EMAIL);
        recruitToken = accessToken(mockMvc, TEAM_RECRUIT_EMAIL);
        otherManagerToken = accessToken(mockMvc, OTHER_MANAGER_EMAIL);
        otherRecruitToken = accessToken(mockMvc, OTHER_RECRUIT_EMAIL);

        expectedActiveRecruits = jdbc.queryForObject(
                "SELECT COUNT(*) FROM users WHERE role = 'RECRUIT' AND active = TRUE", Long.class);
        expectedActiveManagers = jdbc.queryForObject(
                "SELECT COUNT(*) FROM users WHERE role = 'MANAGER' AND active = TRUE", Long.class);

        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        LocalDate yesterday = today.minusDays(1);
        LocalDate tomorrow = today.plusDays(1);

        // Tasks for seeded recruit (under managerId):
        // 1 TODO (overdue), 1 IN_PROGRESS (not overdue), 1 BLOCKED (overdue), 1 DONE (past due -> NOT overdue)
        createTask(managerToken, recruitId, "Complete orientation", "ORIENTATION", yesterday);
        Long inProgressTaskId = createTask(recruitToken, null, "Complete security training", "TRAINING", tomorrow);
        transitionTask(recruitToken, inProgressTaskId, "IN_PROGRESS");
        Long blockedTaskId = createTask(managerToken, recruitId, "Request VPN access", "ACCESS_SETUP", yesterday);
        transitionTask(recruitToken, blockedTaskId, "BLOCKED");
        Long doneTaskId = createTask(recruitToken, null, "Read engineering handbook", "DOCUMENTATION", yesterday);
        transitionTask(recruitToken, doneTaskId, "IN_PROGRESS");
        transitionTask(recruitToken, doneTaskId, "DONE");

        // Tasks for otherRecruit (under otherManagerId): 1 DONE, 1 TODO (not overdue)
        Long otherDoneTaskId = createTask(otherManagerToken, otherRecruitId, "Starter project", "PROJECT", yesterday);
        transitionTask(otherRecruitToken, otherDoneTaskId, "IN_PROGRESS");
        transitionTask(otherRecruitToken, otherDoneTaskId, "DONE");
        createTask(otherRecruitToken, null, "Team intro", "OTHER", tomorrow);

        // Issues for seeded recruit: 1 HIGH OPEN, 1 MEDIUM IN_PROGRESS, 1 LOW CLOSED (excluded from open)
        createIssue(recruitToken, "Laptop provisioning delayed", "Waiting on IT ticket", "HIGH");
        Long inProgressIssueId = createIssue(recruitToken, "SSO login error", "Cannot access wiki", "MEDIUM");
        transitionIssue(managerToken, inProgressIssueId, "IN_PROGRESS");
        Long closedIssueId = createIssue(recruitToken, "Badge pickup", "Front desk closed", "LOW");
        transitionIssue(managerToken, closedIssueId, "IN_PROGRESS");
        transitionIssue(managerToken, closedIssueId, "RESOLVED");
        transitionIssue(recruitToken, closedIssueId, "CLOSED");

        // Issue for otherRecruit: 1 HIGH OPEN
        createIssue(otherRecruitToken, "Git access missing", "Need org invite", "HIGH");

        // Feedback:
        // manager -> recruit: ratings 5, 4, null (count=3, rated=2, avg=4.5)
        createFeedback(managerToken, recruitId, 5, "Strong onboarding start");
        createFeedback(managerToken, recruitId, 4, "Great collaboration");
        createFeedback(managerToken, recruitId, null, "Weekly check-in note");
        // recruit -> manager: rating 5 (counts toward dashboard feedbackCount, not recruit-received report)
        createFeedback(recruitToken, managerId, 5, "Very supportive mentor");
        // otherManager -> otherRecruit: rating 2 (count=1, rated=1, avg=2.0)
        createFeedback(otherManagerToken, otherRecruitId, 2, "Needs follow-up on milestones");

        // Notes:
        // recruit: 1 private, 1 shared
        createNote(recruitToken, "Recruit private journal", "Private reflections", true);
        createNote(recruitToken, "Recruit shared summary", "Shared weekly update", false);
        // manager: 1 private
        createNote(managerToken, "Manager private prep", "1:1 talking points", true);
        // otherRecruit: 1 private, 1 shared
        createNote(otherRecruitToken, "Other recruit private", "Personal notes", true);
        createNote(otherRecruitToken, "Other recruit shared", "Shared progress", false);
        // admin: 1 private
        createNote(adminToken, "Admin private memo", "Cohort overview", true);
    }

    @AfterEach
    void tearDownData() {
        cleanTestData();
    }

    @Test
    @DisplayName("TC-DASH-001 Recruit dashboard summary matches own real tasks, issues, feedback, and notes")
    void recruitDashboardSummaryAndForbiddenRecruits() throws Exception {
        mockMvc.perform(get("/api/v1/dashboard/summary").header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.role").value("RECRUIT"))
                .andExpect(jsonPath("$.tasksByStatus.todo").value(1))
                .andExpect(jsonPath("$.tasksByStatus.inProgress").value(1))
                .andExpect(jsonPath("$.tasksByStatus.blocked").value(1))
                .andExpect(jsonPath("$.tasksByStatus.done").value(1))
                .andExpect(jsonPath("$.tasksByStatus.total").value(4))
                .andExpect(jsonPath("$.overdueTasks").value(2))
                .andExpect(jsonPath("$.openIssues").value(2))
                .andExpect(jsonPath("$.feedbackCount").value(4))
                .andExpect(jsonPath("$.notesCount").value(2))
                .andExpect(jsonPath("$.activeRecruits").value(nullValue()))
                .andExpect(jsonPath("$.activeManagers").value(nullValue()));

        mockMvc.perform(get("/api/v1/dashboard/recruits").header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    @DisplayName("TC-DASH-002 Manager dashboard summary and recruits progress scope to assigned team")
    void managerDashboardSummaryAndTeamRecruits() throws Exception {
        mockMvc.perform(get("/api/v1/dashboard/summary").header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("MANAGER"))
                .andExpect(jsonPath("$.tasksByStatus.todo").value(1))
                .andExpect(jsonPath("$.tasksByStatus.inProgress").value(1))
                .andExpect(jsonPath("$.tasksByStatus.blocked").value(1))
                .andExpect(jsonPath("$.tasksByStatus.done").value(1))
                .andExpect(jsonPath("$.tasksByStatus.total").value(4))
                .andExpect(jsonPath("$.overdueTasks").value(2))
                .andExpect(jsonPath("$.openIssues").value(2))
                .andExpect(jsonPath("$.feedbackCount").value(4))
                .andExpect(jsonPath("$.notesCount").value(2))
                .andExpect(jsonPath("$.activeRecruits").value(1))
                .andExpect(jsonPath("$.activeManagers").value(nullValue()));

        mockMvc.perform(get("/api/v1/dashboard/recruits").header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].recruitId").value(recruitId))
                .andExpect(jsonPath("$.items[0].fullName").value("Jordan TeamRecruit"))
                .andExpect(jsonPath("$.items[0].managerId").value(managerId))
                .andExpect(jsonPath("$.items[0].managerName").value("Taylor TeamManager"))
                .andExpect(jsonPath("$.items[0].tasksDone").value(1))
                .andExpect(jsonPath("$.items[0].tasksTotal").value(4))
                .andExpect(jsonPath("$.items[0].completionPercent").value(25.0))
                .andExpect(jsonPath("$.items[0].overdueTasks").value(2))
                .andExpect(jsonPath("$.items[0].openIssues").value(2));
    }

    @Test
    @DisplayName("TC-DASH-003 Admin dashboard summary and recruits progress aggregate across all teams")
    void adminDashboardSummaryAndAllRecruits() throws Exception {
        mockMvc.perform(get("/api/v1/dashboard/summary")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/dashboard/recruits")).andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/dashboard/summary").header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ADMIN"))
                .andExpect(jsonPath("$.tasksByStatus.todo").value(2))
                .andExpect(jsonPath("$.tasksByStatus.inProgress").value(1))
                .andExpect(jsonPath("$.tasksByStatus.blocked").value(1))
                .andExpect(jsonPath("$.tasksByStatus.done").value(2))
                .andExpect(jsonPath("$.tasksByStatus.total").value(6))
                .andExpect(jsonPath("$.overdueTasks").value(2))
                .andExpect(jsonPath("$.openIssues").value(3))
                .andExpect(jsonPath("$.feedbackCount").value(5))
                .andExpect(jsonPath("$.notesCount").value(3))
                .andExpect(jsonPath("$.activeRecruits").value(expectedActiveRecruits))
                .andExpect(jsonPath("$.activeManagers").value(expectedActiveManagers));

        mockMvc.perform(get("/api/v1/dashboard/recruits").header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.recruitId == " + recruitId + ")].completionPercent")
                        .value(contains(25.0)))
                .andExpect(jsonPath("$.items[?(@.recruitId == " + recruitId + ")].overdueTasks")
                        .value(contains(2)))
                .andExpect(jsonPath("$.items[?(@.recruitId == " + recruitId + ")].openIssues")
                        .value(contains(2)))
                .andExpect(jsonPath("$.items[?(@.recruitId == " + otherRecruitId + ")].completionPercent")
                        .value(contains(50.0)))
                .andExpect(jsonPath("$.items[?(@.recruitId == " + otherRecruitId + ")].overdueTasks")
                        .value(contains(0)))
                .andExpect(jsonPath("$.items[?(@.recruitId == " + otherRecruitId + ")].openIssues")
                        .value(contains(1)))
                .andExpect(jsonPath("$.items[?(@.recruitId == " + unassignedRecruitId + ")].completionPercent")
                        .value(contains(0.0)))
                .andExpect(jsonPath("$.items[?(@.recruitId == " + unassignedRecruitId + ")].managerId")
                        .value(contains(nullValue())));
    }

    @Test
    @DisplayName("TC-RPT-001 Recruit progress report returns scoped JSON and CSV with date and recruit filters")
    void recruitProgressReportJsonCsvFiltersAndScope() throws Exception {
        mockMvc.perform(get("/api/v1/reports/recruit-progress")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isForbidden());

        // Manager sees only own team recruit
        mockMvc.perform(get("/api/v1/reports/recruit-progress")
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].recruitId").value(recruitId))
                .andExpect(jsonPath("$.items[0].tasksDone").value(1))
                .andExpect(jsonPath("$.items[0].tasksTotal").value(4))
                .andExpect(jsonPath("$.items[0].completionPercent").value(25.0))
                .andExpect(jsonPath("$.items[0].overdueTasks").value(2))
                .andExpect(jsonPath("$.items[0].openIssues").value(2));

        // Manager cannot filter to another manager's recruit (404)
        mockMvc.perform(get("/api/v1/reports/recruit-progress")
                        .param("recruitId", String.valueOf(otherRecruitId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isNotFound());

        // Invalid date range returns 400 problem+json
        mockMvc.perform(get("/api/v1/reports/recruit-progress")
                        .param("from", "2026-06-10")
                        .param("to", "2026-06-01")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        // Admin filter by recruitId + matching date window
        LocalDate from = LocalDate.now(ZoneOffset.UTC).minusDays(1);
        LocalDate to = LocalDate.now(ZoneOffset.UTC).plusDays(1);
        mockMvc.perform(get("/api/v1/reports/recruit-progress")
                        .param("from", from.toString())
                        .param("to", to.toString())
                        .param("recruitId", String.valueOf(otherRecruitId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.from").value(from.toString()))
                .andExpect(jsonPath("$.to").value(to.toString()))
                .andExpect(jsonPath("$.recruitId").value(otherRecruitId))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].tasksDone").value(1))
                .andExpect(jsonPath("$.items[0].tasksTotal").value(2))
                .andExpect(jsonPath("$.items[0].completionPercent").value(50.0))
                .andExpect(jsonPath("$.items[0].openIssues").value(1));

        // Past date window yields 0 tasks/issues for the recruit
        mockMvc.perform(get("/api/v1/reports/recruit-progress")
                        .param("from", "2020-01-01")
                        .param("to", "2020-01-31")
                        .param("recruitId", String.valueOf(recruitId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].tasksTotal").value(0))
                .andExpect(jsonPath("$.items[0].openIssues").value(0));

        // CSV export
        String csv = mockMvc.perform(get("/api/v1/reports/recruit-progress")
                        .param("recruitId", String.valueOf(otherRecruitId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .header(HttpHeaders.ACCEPT, "text/csv"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/csv"))
                .andExpect(header().string(
                        HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"recruit-progress.csv\""))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(csv)
                .startsWith(
                        "recruitId,fullName,email,managerName,startDate,active,tasksDone,tasksTotal,completionPercent,overdueTasks,openIssues\r\n")
                .contains(otherRecruitId
                        + ",Alex Beta,"
                        + OTHER_RECRUIT_EMAIL
                        + ",Casey OtherManager,2026-02-01,true,1,2,50.0,0,1\r\n");
    }

    @Test
    @DisplayName("TC-RPT-002 Tasks report returns category/status breakdown in JSON and CSV with filters and role scoping")
    void tasksReportJsonCsvFiltersAndScope() throws Exception {
        mockMvc.perform(get("/api/v1/reports/tasks").header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isForbidden());

        // Manager sees only own team's 4 tasks
        mockMvc.perform(get("/api/v1/reports/tasks").header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.totalTasks").value(4))
                .andExpect(jsonPath("$.items", hasSize(4)))
                .andExpect(jsonPath("$.items[?(@.category=='ACCESS_SETUP' && @.status=='BLOCKED')].count")
                        .value(contains(1)))
                .andExpect(jsonPath("$.items[?(@.category=='DOCUMENTATION' && @.status=='DONE')].count")
                        .value(contains(1)))
                .andExpect(jsonPath("$.items[?(@.category=='ORIENTATION' && @.status=='TODO')].count")
                        .value(contains(1)))
                .andExpect(jsonPath("$.items[?(@.category=='TRAINING' && @.status=='IN_PROGRESS')].count")
                        .value(contains(1)));

        // Manager cannot query another team's recruit
        mockMvc.perform(get("/api/v1/reports/tasks")
                        .param("recruitId", String.valueOf(otherRecruitId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isNotFound());

        // Admin sees all 6 tasks across teams
        mockMvc.perform(get("/api/v1/reports/tasks").header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalTasks").value(6))
                .andExpect(jsonPath("$.items", hasSize(6)));

        // Admin filtered by recruitId and date window
        LocalDate from = LocalDate.now(ZoneOffset.UTC).minusDays(1);
        LocalDate to = LocalDate.now(ZoneOffset.UTC).plusDays(1);
        mockMvc.perform(get("/api/v1/reports/tasks")
                        .param("from", from.toString())
                        .param("to", to.toString())
                        .param("recruitId", String.valueOf(otherRecruitId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalTasks").value(2))
                .andExpect(jsonPath("$.items[?(@.category=='PROJECT' && @.status=='DONE')].count")
                        .value(contains(1)))
                .andExpect(jsonPath("$.items[?(@.category=='OTHER' && @.status=='TODO')].count")
                        .value(contains(1)));

        // Past date window excludes newly created tasks
        mockMvc.perform(get("/api/v1/reports/tasks")
                        .param("from", "2020-01-01")
                        .param("to", "2020-01-31")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalTasks").value(0))
                .andExpect(jsonPath("$.items", hasSize(0)));

        // CSV export
        String csv = mockMvc.perform(get("/api/v1/reports/tasks")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .header(HttpHeaders.ACCEPT, "text/csv"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/csv"))
                .andExpect(header().string(
                        HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"tasks-report.csv\""))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(csv)
                .startsWith("category,status,count\r\n")
                .contains("ORIENTATION,TODO,1\r\n")
                .contains("PROJECT,DONE,1\r\n");
    }

    @Test
    @DisplayName("TC-RPT-003 Issues aging report returns open issue buckets in JSON and CSV with filters and role scoping")
    void issuesAgingReportJsonCsvFiltersAndScope() throws Exception {
        mockMvc.perform(get("/api/v1/reports/issues").header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isForbidden());

        // Manager sees 2 open issues (1 HIGH, 1 MEDIUM in 0-2d); CLOSED issue is excluded
        mockMvc.perform(get("/api/v1/reports/issues").header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.totalOpenIssues").value(2))
                .andExpect(jsonPath("$.items", hasSize(9)))
                .andExpect(jsonPath("$.items[?(@.ageBucket=='0-2d' && @.priority=='HIGH')].count")
                        .value(contains(1)))
                .andExpect(jsonPath("$.items[?(@.ageBucket=='0-2d' && @.priority=='MEDIUM')].count")
                        .value(contains(1)))
                .andExpect(jsonPath("$.items[?(@.ageBucket=='0-2d' && @.priority=='LOW')].count")
                        .value(contains(0)));

        // Manager cannot query another team's recruit
        mockMvc.perform(get("/api/v1/reports/issues")
                        .param("recruitId", String.valueOf(otherRecruitId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isNotFound());

        // Admin sees all 3 open issues (2 HIGH, 1 MEDIUM in 0-2d)
        mockMvc.perform(get("/api/v1/reports/issues").header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalOpenIssues").value(3))
                .andExpect(jsonPath("$.items[?(@.ageBucket=='0-2d' && @.priority=='HIGH')].count")
                        .value(contains(2)))
                .andExpect(jsonPath("$.items[?(@.ageBucket=='0-2d' && @.priority=='MEDIUM')].count")
                        .value(contains(1)));

        // Admin filtered by recruitId and matching date window
        LocalDate from = LocalDate.now(ZoneOffset.UTC).minusDays(1);
        LocalDate to = LocalDate.now(ZoneOffset.UTC).plusDays(1);
        mockMvc.perform(get("/api/v1/reports/issues")
                        .param("from", from.toString())
                        .param("to", to.toString())
                        .param("recruitId", String.valueOf(otherRecruitId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalOpenIssues").value(1))
                .andExpect(jsonPath("$.items[?(@.ageBucket=='0-2d' && @.priority=='HIGH')].count")
                        .value(contains(1)));

        // Past date window returns 0 open issues
        mockMvc.perform(get("/api/v1/reports/issues")
                        .param("from", "2020-01-01")
                        .param("to", "2020-01-31")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalOpenIssues").value(0));

        // CSV export
        String csv = mockMvc.perform(get("/api/v1/reports/issues")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .header(HttpHeaders.ACCEPT, "text/csv"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/csv"))
                .andExpect(header().string(
                        HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"issues-report.csv\""))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(csv)
                .startsWith("ageBucket,priority,count\r\n")
                .contains("0-2d,HIGH,2\r\n")
                .contains("0-2d,MEDIUM,1\r\n");
    }

    @Test
    @DisplayName("TC-RPT-004 Feedback report returns counts and average ratings in JSON and CSV with filters and role scoping")
    void feedbackReportJsonCsvFiltersAndScope() throws Exception {
        mockMvc.perform(get("/api/v1/reports/feedback").header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isForbidden());

        // Manager sees only own team recruit: 3 received, 2 rated, avg=4.5
        mockMvc.perform(get("/api/v1/reports/feedback").header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].recruitId").value(recruitId))
                .andExpect(jsonPath("$.items[0].feedbackCount").value(3))
                .andExpect(jsonPath("$.items[0].ratedFeedbackCount").value(2))
                .andExpect(jsonPath("$.items[0].averageRating").value(4.5));

        // Manager cannot query another team's recruit
        mockMvc.perform(get("/api/v1/reports/feedback")
                        .param("recruitId", String.valueOf(otherRecruitId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isNotFound());

        // Admin sees all recruits including otherRecruit (avg 2.0) and unassignedRecruit (null avg)
        mockMvc.perform(get("/api/v1/reports/feedback").header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.recruitId == " + recruitId + ")].averageRating")
                        .value(contains(4.5)))
                .andExpect(jsonPath("$.items[?(@.recruitId == " + otherRecruitId + ")].feedbackCount")
                        .value(contains(1)))
                .andExpect(jsonPath("$.items[?(@.recruitId == " + otherRecruitId + ")].averageRating")
                        .value(contains(2.0)))
                .andExpect(jsonPath("$.items[?(@.recruitId == " + unassignedRecruitId + ")].feedbackCount")
                        .value(contains(0)))
                .andExpect(jsonPath("$.items[?(@.recruitId == " + unassignedRecruitId + ")].averageRating")
                        .value(contains(nullValue())));

        // Admin filtered by recruitId + matching date window
        LocalDate from = LocalDate.now(ZoneOffset.UTC).minusDays(1);
        LocalDate to = LocalDate.now(ZoneOffset.UTC).plusDays(1);
        mockMvc.perform(get("/api/v1/reports/feedback")
                        .param("from", from.toString())
                        .param("to", to.toString())
                        .param("recruitId", String.valueOf(recruitId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].feedbackCount").value(3))
                .andExpect(jsonPath("$.items[0].averageRating").value(4.5));

        // Past date window yields 0 feedback and null averageRating
        mockMvc.perform(get("/api/v1/reports/feedback")
                        .param("from", "2020-01-01")
                        .param("to", "2020-01-31")
                        .param("recruitId", String.valueOf(recruitId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].feedbackCount").value(0))
                .andExpect(jsonPath("$.items[0].averageRating").value(nullValue()));

        // CSV export
        String csv = mockMvc.perform(get("/api/v1/reports/feedback")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .header(HttpHeaders.ACCEPT, "text/csv"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/csv"))
                .andExpect(header().string(
                        HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"feedback-report.csv\""))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(csv)
                .startsWith("recruitId,fullName,email,feedbackCount,ratedFeedbackCount,averageRating\r\n")
                .contains(recruitId + ",Jordan TeamRecruit," + TEAM_RECRUIT_EMAIL + ",3,2,4.5\r\n")
                .contains(otherRecruitId + ",Alex Beta," + OTHER_RECRUIT_EMAIL + ",1,1,2.0\r\n");
    }

    private Long createUser(String email, String fullName, String role, Long assignedManagerId, LocalDate startDate)
            throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("email", email);
        body.put("fullName", fullName);
        body.put("role", role);
        if (assignedManagerId != null) {
            body.put("managerId", assignedManagerId);
        }
        if (startDate != null) {
            body.put("startDate", startDate.toString());
        }
        body.put("temporaryPassword", DEV_PASSWORD);

        String response = mockMvc.perform(post("/api/v1/users")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(body)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return read(response).get("id").asLong();
    }

    private Long createTask(String token, Long targetRecruitId, String title, String category, LocalDate dueDate)
            throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        if (targetRecruitId != null) {
            body.put("recruitId", targetRecruitId);
        }
        body.put("title", title);
        body.put("description", "Task details for " + title);
        body.put("category", category);
        if (dueDate != null) {
            body.put("dueDate", dueDate.toString());
        }

        String response = mockMvc.perform(post("/api/v1/tasks")
                        .header(HttpHeaders.AUTHORIZATION, bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(body)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return read(response).get("id").asLong();
    }

    private void transitionTask(String token, Long taskId, String statusValue) throws Exception {
        mockMvc.perform(patch("/api/v1/tasks/{id}/status", taskId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("status", statusValue))))
                .andExpect(status().isOk());
    }

    private Long createIssue(String token, String title, String description, String priority) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", title);
        body.put("description", description);
        body.put("priority", priority);

        String response = mockMvc.perform(post("/api/v1/issues")
                        .header(HttpHeaders.AUTHORIZATION, bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(body)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return read(response).get("id").asLong();
    }

    private void transitionIssue(String token, Long issueId, String statusValue) throws Exception {
        mockMvc.perform(patch("/api/v1/issues/{id}/status", issueId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("status", statusValue))))
                .andExpect(status().isOk());
    }

    private void createFeedback(String token, Long recipientId, Integer rating, String text) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("recipientId", recipientId);
        body.put("body", text);
        if (rating != null) {
            body.put("rating", rating);
        }

        mockMvc.perform(post("/api/v1/feedback")
                        .header(HttpHeaders.AUTHORIZATION, bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(body)))
                .andExpect(status().isCreated());
    }

    private void createNote(String token, String title, String text, boolean isPrivate) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("entryDate", LocalDate.now(ZoneOffset.UTC).toString());
        body.put("title", title);
        body.put("body", text);
        body.put("isPrivate", isPrivate);

        mockMvc.perform(post("/api/v1/notes")
                        .header(HttpHeaders.AUTHORIZATION, bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(body)))
                .andExpect(status().isCreated());
    }

    private void cleanTestData() {
        jdbc.update("DELETE FROM issue_comments");
        jdbc.update("DELETE FROM notes");
        jdbc.update("DELETE FROM feedback");
        jdbc.update("DELETE FROM issues");
        jdbc.update("DELETE FROM tasks");
        jdbc.update(
                "DELETE FROM refresh_tokens WHERE user_id IN (SELECT id FROM users WHERE email LIKE ?)",
                "%" + TEST_DOMAIN);
        jdbc.update(
                "DELETE FROM password_reset_tokens WHERE user_id IN (SELECT id FROM users WHERE email LIKE ?)",
                "%" + TEST_DOMAIN);
        jdbc.update("UPDATE users SET manager_id = NULL WHERE email LIKE ?", "%" + TEST_DOMAIN);
        jdbc.update("DELETE FROM users WHERE email LIKE ?", "%" + TEST_DOMAIN);
    }
}
