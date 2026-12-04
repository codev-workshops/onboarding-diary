package com.onboardingdiary.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.onboardingdiary.config.BusinessTime;
import com.onboardingdiary.domain.Department;
import com.onboardingdiary.domain.Feedback;
import com.onboardingdiary.domain.FeedbackStatus;
import com.onboardingdiary.domain.FeedbackType;
import com.onboardingdiary.domain.Issue;
import com.onboardingdiary.domain.IssueSeverity;
import com.onboardingdiary.domain.IssueStatus;
import com.onboardingdiary.domain.Task;
import com.onboardingdiary.domain.TaskCategory;
import com.onboardingdiary.domain.TaskIssueLink;
import com.onboardingdiary.domain.TaskPriority;
import com.onboardingdiary.domain.TaskStatus;
import com.onboardingdiary.domain.TimeEntry;
import com.onboardingdiary.domain.User;
import com.onboardingdiary.domain.UserRole;
import com.onboardingdiary.repository.DepartmentRepository;
import com.onboardingdiary.repository.FeedbackRepository;
import com.onboardingdiary.repository.IssueRepository;
import com.onboardingdiary.repository.TaskCategoryRepository;
import com.onboardingdiary.repository.TaskIssueLinkRepository;
import com.onboardingdiary.repository.TaskRepository;
import com.onboardingdiary.repository.TimeEntryRepository;
import com.onboardingdiary.repository.UserRepository;
import com.onboardingdiary.security.JwtService;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ManagementReportIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private TaskCategoryRepository taskCategoryRepository;
    @Autowired private TaskRepository taskRepository;
    @Autowired private IssueRepository issueRepository;
    @Autowired private TaskIssueLinkRepository taskIssueLinkRepository;
    @Autowired private FeedbackRepository feedbackRepository;
    @Autowired private TimeEntryRepository timeEntryRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtService jwtService;
    @Autowired private BusinessTime businessTime;

    private Department engDept;
    private Department qaDept;
    private TaskCategory cat;
    private User admin;
    private User managerA;
    private User managerB;
    private User recruitA;
    private User recruitB;
    private String adminToken;
    private String managerAToken;
    private String recruitAToken;

    @BeforeEach
    void setUp() {
        engDept = departmentRepository.findAll().stream().findFirst().orElseThrow();
        qaDept = departmentRepository.findAll().stream().skip(1).findFirst().orElse(engDept);
        cat = taskCategoryRepository.findAll().stream()
                .filter(c -> c.getDepartment() == null || c.getDepartment().getId().equals(engDept.getId()))
                .findFirst().orElseThrow();

        admin = saveUser("rpt-admin@example.com", "Admin Rpt", UserRole.ADMIN, engDept, null, null);
        managerA = saveUser("rpt-mgra@example.com", "Alice Manager", UserRole.MANAGER, engDept, null, null);
        managerB = saveUser("rpt-mgrb@example.com", "Bob Manager", UserRole.MANAGER, qaDept, null, null);
        recruitA = saveUser("rpt-reca@example.com", "Rohan Recruit", UserRole.RECRUIT, engDept, managerA, LocalDate.of(2026, 10, 15));
        recruitB = saveUser("rpt-recb@example.com", "Sara Recruit", UserRole.RECRUIT, qaDept, managerB, LocalDate.of(2026, 11, 2));

        adminToken = jwtService.generateToken(admin);
        managerAToken = jwtService.generateToken(managerA);
        recruitAToken = jwtService.generateToken(recruitA);
    }

    @Test
    void recruitProgressMatchesDashboardAndEnforcesScopeAndPrivacy() throws Exception {
        LocalDate today = businessTime.today();
        Instant now = businessTime.now();

        Task completed = saveTask(recruitA, managerA, "Done Task", TaskStatus.COMPLETED, TaskPriority.HIGH,
                today.minusDays(5), today.minusDays(1), new BigDecimal("4.00"), now.minus(1, ChronoUnit.DAYS));
        saveTask(recruitA, managerA, "Blocked Overdue Task", TaskStatus.BLOCKED, TaskPriority.MEDIUM,
                today.minusDays(4), today.minusDays(2), new BigDecimal("2.50"), null);
        saveTask(recruitA, managerA, "Draft Hidden", TaskStatus.DRAFT, TaskPriority.LOW,
                today.minusDays(3), today.minusDays(5), new BigDecimal("10.00"), null);
        saveTimeEntry(completed, recruitA, today.minusDays(2), 90);

        saveIssue(recruitA, "Resolved Issue", IssueStatus.RESOLVED, IssueSeverity.HIGH,
                today.minusDays(6), now.minus(4, ChronoUnit.DAYS), now.minus(2, ChronoUnit.DAYS));
        saveIssue(recruitA, "Open Crit", IssueStatus.OPEN, IssueSeverity.CRITICAL,
                today.minusDays(2), now.minus(2, ChronoUnit.DAYS), null);
        saveIssue(recruitA, "Draft Issue", IssueStatus.DRAFT, IssueSeverity.CRITICAL,
                today.minusDays(1), null, null);

        saveFeedback(recruitA, "Great mentors", FeedbackType.POSITIVE, FeedbackStatus.SUBMITTED, today.minusDays(2));
        saveFeedback(recruitA, "Draft feedback", FeedbackType.CONCERN, FeedbackStatus.DRAFT, today.minusDays(1));

        // Compare Recruit Progress Summary with Dashboard KPIs
        MvcResult dashRes = mockMvc.perform(get("/api/dashboard")
                        .header("Authorization", "Bearer " + recruitAToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode dashTasks = objectMapper.readTree(dashRes.getResponse().getContentAsString()).get("tasks");

        mockMvc.perform(get("/api/reports/recruit-progress/" + recruitA.getId())
                        .header("Authorization", "Bearer " + recruitAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalTasks").value(dashTasks.get("total").asLong()))
                .andExpect(jsonPath("$.completedTasks").value(dashTasks.get("completed").asLong()))
                .andExpect(jsonPath("$.blockedTasks").value(dashTasks.get("blocked").asLong()))
                .andExpect(jsonPath("$.overdueTasks").value(dashTasks.get("overdue").asLong()))
                .andExpect(jsonPath("$.estimatedHours").value(6.5))
                .andExpect(jsonPath("$.loggedHours").value(1.5))
                .andExpect(jsonPath("$.averageDaysToResolve").value(2.0))
                .andExpect(jsonPath("$.issuesByResolutionTime.UNDER_1_DAY").value(0))
                .andExpect(jsonPath("$.issuesByResolutionTime.DAYS_1_3").value(1))
                .andExpect(jsonPath("$.issuesByResolutionTime.DAYS_4_7").value(0))
                .andExpect(jsonPath("$.issuesByResolutionTime.DAYS_8_PLUS").value(0))
                .andExpect(jsonPath("$.feedbackByType.POSITIVE").value(1))
                .andExpect(jsonPath("$.feedbackByType.CONCERN").value(0));

        // CSV export contains matching sections
        mockMvc.perform(get("/api/reports/export")
                        .param("type", "RECRUIT_PROGRESS")
                        .header("Authorization", "Bearer " + recruitAToken))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Section,Label,Value")))
                .andExpect(content().string(containsString("Summary,Published Tasks,2")))
                .andExpect(content().string(containsString("Summary,Logged Hours,1.5")))
                .andExpect(content().string(containsString("Issues by Resolution Time,DAYS_1_3,1")));

        // Recruit cannot view another recruit's summary or management reports
        mockMvc.perform(get("/api/reports/recruit-progress/" + recruitB.getId())
                        .header("Authorization", "Bearer " + recruitAToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/reports/team-rollup")
                        .header("Authorization", "Bearer " + recruitAToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/reports/open-risks")
                        .header("Authorization", "Bearer " + recruitAToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/reports/feedback-themes")
                        .header("Authorization", "Bearer " + recruitAToken))
                .andExpect(status().isForbidden());

        // Manager A can view recruit A, forbidden for recruit B
        mockMvc.perform(get("/api/reports/recruit-progress/" + recruitA.getId())
                        .header("Authorization", "Bearer " + managerAToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/reports/recruit-progress/" + recruitB.getId())
                        .header("Authorization", "Bearer " + managerAToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void teamRollupScopesByRoleAndComputesAllColumns() throws Exception {
        LocalDate today = businessTime.today();
        Instant now = businessTime.now();

        Task t = saveTask(recruitA, managerA, "T1", TaskStatus.COMPLETED, TaskPriority.HIGH,
                today.minusDays(2), today.plusDays(2), new BigDecimal("3.00"), now);
        saveTimeEntry(t, recruitA, today.minusDays(1), 120);
        saveIssue(recruitA, "Crit Issue", IssueStatus.OPEN, IssueSeverity.CRITICAL, today.minusDays(1), now, null);
        saveFeedback(recruitA, "Good", FeedbackType.POSITIVE, FeedbackStatus.SUBMITTED, today);

        saveTask(recruitB, managerB, "T2", TaskStatus.TODO, TaskPriority.LOW,
                today.minusDays(3), today.minusDays(1), new BigDecimal("1.00"), null);

        // Manager A sees only recruit A
        mockMvc.perform(get("/api/reports/team-rollup")
                        .header("Authorization", "Bearer " + managerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows", hasSize(1)))
                .andExpect(jsonPath("$.rows[0].recruitId").value(recruitA.getId().toString()))
                .andExpect(jsonPath("$.rows[0].tasksPublished").value(1))
                .andExpect(jsonPath("$.rows[0].tasksCompleted").value(1))
                .andExpect(jsonPath("$.rows[0].loggedHours").value(2.0))
                .andExpect(jsonPath("$.rows[0].openHighCriticalIssues").value(1))
                .andExpect(jsonPath("$.rows[0].feedbackPositive").value(1))
                .andExpect(jsonPath("$.rows[0].lastActivityDate").value(today.toString()));

        // Admin sees both recruits and can filter by manager_id
        mockMvc.perform(get("/api/reports/team-rollup")
                        .param("manager_id", managerB.getId().toString())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows", hasSize(1)))
                .andExpect(jsonPath("$.rows[0].recruitId").value(recruitB.getId().toString()))
                .andExpect(jsonPath("$.rows[0].tasksOverdue").value(1));

        // CSV export
        mockMvc.perform(get("/api/reports/export")
                        .param("type", "TEAM_ROLLUP")
                        .header("Authorization", "Bearer " + managerAToken))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Recruit,Email,Department,Manager")))
                .andExpect(content().string(containsString("Rohan Recruit")));
    }

    @Test
    void openRisksIncludesHighCriticalAndBlockingAndSortsBySeverityThenAge() throws Exception {
        LocalDate today = businessTime.today();
        Instant now = businessTime.now();

        saveIssue(recruitA, "New Critical", IssueStatus.OPEN, IssueSeverity.CRITICAL,
                today.minusDays(1), now.minus(1, ChronoUnit.DAYS), null);
        saveIssue(recruitA, "Old High", IssueStatus.IN_PROGRESS, IssueSeverity.HIGH,
                today.minusDays(10), now.minus(10, ChronoUnit.DAYS), null);
        saveIssue(recruitA, "New High", IssueStatus.OPEN, IssueSeverity.HIGH,
                today.minusDays(2), now.minus(2, ChronoUnit.DAYS), null);
        Issue lowBlocking = saveIssue(recruitA, "Low Blocking", IssueStatus.OPEN, IssueSeverity.LOW,
                today.minusDays(5), now.minus(5, ChronoUnit.DAYS), null);
        saveIssue(recruitA, "Low Non-Blocking", IssueStatus.OPEN, IssueSeverity.LOW,
                today.minusDays(8), now.minus(8, ChronoUnit.DAYS), null);
        saveIssue(recruitA, "Resolved Critical", IssueStatus.RESOLVED, IssueSeverity.CRITICAL,
                today.minusDays(4), now.minus(4, ChronoUnit.DAYS), now.minus(1, ChronoUnit.DAYS));

        Task blockedTask = saveTask(recruitA, managerA, "Stuck on VPN", TaskStatus.BLOCKED, TaskPriority.HIGH,
                today.minusDays(5), today.plusDays(1), null, null);
        taskIssueLinkRepository.save(new TaskIssueLink(blockedTask, lowBlocking, recruitA, now));

        mockMvc.perform(get("/api/reports/open-risks")
                        .header("Authorization", "Bearer " + managerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows", hasSize(4)))
                .andExpect(jsonPath("$.rows[0].title").value("New Critical"))
                .andExpect(jsonPath("$.rows[1].title").value("Old High"))
                .andExpect(jsonPath("$.rows[2].title").value("New High"))
                .andExpect(jsonPath("$.rows[3].title").value("Low Blocking"))
                .andExpect(jsonPath("$.rows[3].blockedTaskCount").value(1))
                .andExpect(jsonPath("$.rows[3].blockedTaskTitles[0]").value("Stuck on VPN"));

        mockMvc.perform(get("/api/reports/export")
                        .param("type", "OPEN_RISKS")
                        .header("Authorization", "Bearer " + managerAToken))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Stuck on VPN")));
    }

    @Test
    void feedbackThemesGroupsByRecruitSinceCohortAndDepartment() throws Exception {
        LocalDate today = businessTime.today();

        saveFeedback(recruitA, "P1", FeedbackType.POSITIVE, FeedbackStatus.SUBMITTED, today.minusDays(3));
        saveFeedback(recruitA, "P2", FeedbackType.POSITIVE, FeedbackStatus.CLOSED, today.minusDays(2));
        saveFeedback(recruitA, "S1", FeedbackType.SUGGESTION, FeedbackStatus.SUBMITTED, today.minusDays(1));
        saveFeedback(recruitA, "Draft", FeedbackType.CONCERN, FeedbackStatus.DRAFT, today);

        saveFeedback(recruitB, "C1", FeedbackType.CONCERN, FeedbackStatus.CLOSED, today.minusDays(1));

        MvcResult res = mockMvc.perform(get("/api/reports/feedback-themes")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode rows = objectMapper.readTree(res.getResponse().getContentAsString()).get("rows");
        JsonNode octRow = null;
        JsonNode novRow = null;
        for (JsonNode r : rows) {
            if ("2026-10".equals(r.get("cohort").asText()) && engDept.getName().equals(r.get("departmentName").asText())) {
                octRow = r;
            }
            if ("2026-11".equals(r.get("cohort").asText()) && qaDept.getName().equals(r.get("departmentName").asText())) {
                novRow = r;
            }
        }
        assertThat(octRow).isNotNull();
        assertThat(octRow.get("positiveCount").asLong()).isEqualTo(2);
        assertThat(octRow.get("suggestionCount").asLong()).isEqualTo(1);
        assertThat(octRow.get("concernCount").asLong()).isEqualTo(0);
        assertThat(octRow.get("openCount").asLong()).isEqualTo(2);
        assertThat(octRow.get("closedCount").asLong()).isEqualTo(1);
        assertThat(octRow.get("positivePercent").asDouble()).isEqualTo(66.7);

        assertThat(novRow).isNotNull();
        assertThat(novRow.get("concernCount").asLong()).isEqualTo(1);
        assertThat(novRow.get("concernPercent").asDouble()).isEqualTo(100.0);

        mockMvc.perform(get("/api/reports/export")
                        .param("type", "FEEDBACK_THEMES")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Cohort,Department,Recruits")))
                .andExpect(content().string(containsString("2026-10")));
    }

    private User saveUser(String email, String name, UserRole role, Department dept, User mgr, LocalDate recruitSince) {
        User u = new User();
        u.setEmail(email);
        u.setName(name);
        u.setPasswordHash(passwordEncoder.encode("Password123!"));
        u.setRole(role);
        u.setDepartment(dept);
        u.setManager(mgr);
        u.setRecruitSince(recruitSince);
        u.setEmailVerifiedAt(Instant.now());
        return userRepository.save(u);
    }

    private Task saveTask(
            User assignee, User creator, String title, TaskStatus status, TaskPriority priority,
            LocalDate entryDate, LocalDate dueDate, BigDecimal est, Instant completedAt
    ) {
        Task t = new Task();
        t.setAssignee(assignee);
        t.setCreator(creator);
        t.setManager(assignee.getManager());
        t.setTitle(title);
        t.setDescription("Details for " + title);
        t.setCategory(cat);
        t.setPriority(priority);
        t.setStatus(status);
        t.setEntryDate(entryDate);
        t.setDueDate(dueDate);
        t.setEstimateHours(est);
        t.setCompletedAt(completedAt);
        return taskRepository.save(t);
    }

    private TimeEntry saveTimeEntry(Task task, User author, LocalDate date, int minutes) {
        TimeEntry te = new TimeEntry();
        te.setTask(task);
        te.setAuthor(author);
        te.setEntryDate(date);
        te.setMinutes(minutes);
        return timeEntryRepository.save(te);
    }

    private Issue saveIssue(
            User owner, String title, IssueStatus status, IssueSeverity severity,
            LocalDate entryDate, Instant publishedAt, Instant resolvedAt
    ) {
        Issue i = new Issue();
        i.setOwner(owner);
        i.setManager(owner.getManager());
        i.setTitle(title);
        i.setDescription("Desc for " + title);
        i.setSeverity(severity);
        i.setStatus(status);
        i.setEntryDate(entryDate);
        i.setPublishedAt(publishedAt);
        i.setResolvedAt(resolvedAt);
        if (status == IssueStatus.RESOLVED) {
            i.setResolutionNotes("Resolved cleanly");
        }
        return issueRepository.save(i);
    }

    private Feedback saveFeedback(
            User owner, String subject, FeedbackType type, FeedbackStatus status, LocalDate entryDate
    ) {
        Feedback f = new Feedback();
        f.setOwner(owner);
        f.setManager(owner.getManager());
        f.setSubject(subject);
        f.setDetails("Details for " + subject);
        f.setType(type);
        f.setStatus(status);
        f.setEntryDate(entryDate);
        return feedbackRepository.save(f);
    }
}
