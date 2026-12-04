package com.onboardingdiary.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.onboardingdiary.domain.AccountStatus;
import com.onboardingdiary.domain.AdditionalNote;
import com.onboardingdiary.domain.Department;
import com.onboardingdiary.domain.Feedback;
import com.onboardingdiary.domain.FeedbackStatus;
import com.onboardingdiary.domain.FeedbackType;
import com.onboardingdiary.domain.Issue;
import com.onboardingdiary.domain.IssueSeverity;
import com.onboardingdiary.domain.IssueStatus;
import com.onboardingdiary.domain.NoteStatus;
import com.onboardingdiary.domain.OwnedDiaryEntry;
import com.onboardingdiary.domain.Task;
import com.onboardingdiary.domain.TaskCategory;
import com.onboardingdiary.domain.TaskPriority;
import com.onboardingdiary.domain.TaskStatus;
import com.onboardingdiary.domain.User;
import com.onboardingdiary.domain.UserRole;
import com.onboardingdiary.repository.AuditEventRepository;
import com.onboardingdiary.repository.AdditionalNoteRepository;
import com.onboardingdiary.repository.DepartmentRepository;
import com.onboardingdiary.repository.FeedbackRepository;
import com.onboardingdiary.repository.IssueRepository;
import com.onboardingdiary.repository.TaskCategoryRepository;
import com.onboardingdiary.repository.TaskRepository;
import com.onboardingdiary.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ReportIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private AuditEventRepository auditEventRepository;

    @Autowired
    private DepartmentRepository departmentRepository;

    @Autowired
    private TaskCategoryRepository taskCategoryRepository;

    @Autowired
    private TaskRepository taskRepository;

    @Autowired
    private IssueRepository issueRepository;

    @Autowired
    private FeedbackRepository feedbackRepository;

    @Autowired
    private AdditionalNoteRepository noteRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private Department engineering;
    private Department otherDepartment;
    private TaskCategory category;
    private User manager;
    private User otherManager;
    private User recruit;
    private User otherRecruit;

    @BeforeEach
    void setUp() {
        auditEventRepository.deleteAll();
        taskRepository.deleteAll();
        issueRepository.deleteAll();
        feedbackRepository.deleteAll();
        noteRepository.deleteAll();
        userRepository.findAll().forEach(u -> {
            if (u.getManager() != null) {
                u.setManager(null);
                userRepository.saveAndFlush(u);
            }
        });
        userRepository.findAll().stream()
                .filter(u -> !"admin@onboardingdiary.local".equalsIgnoreCase(u.getEmail()))
                .forEach(userRepository::delete);

        engineering = departmentRepository.findAll().stream()
                .filter(d -> d.getName().equalsIgnoreCase("Engineering"))
                .findFirst()
                .orElseThrow();
        otherDepartment = departmentRepository.findAll().stream()
                .filter(d -> !d.getId().equals(engineering.getId()))
                .findFirst()
                .orElseThrow();
        category = taskCategoryRepository.findByCode("TRAINING").orElseThrow();

        manager = createUser("Maya Manager", "maya.rep@example.com", UserRole.MANAGER, engineering, null);
        otherManager = createUser("Omar Manager", "omar.rep@example.com", UserRole.MANAGER, otherDepartment, null);
        recruit = createUser("Rohan Recruit", "rohan.rep@example.com", UserRole.RECRUIT, engineering, manager);
        otherRecruit = createUser("Sara Recruit", "sara.rep@example.com", UserRole.RECRUIT, otherDepartment, otherManager);
        createUser("Pending User", "pending.rep@example.com", UserRole.PENDING, null, null);

        task(recruit, LocalDate.of(2026, 12, 1), "Draft task secret", TaskStatus.DRAFT, TaskPriority.LOW);
        task(recruit, LocalDate.of(2026, 12, 2), "=SUM(A1:A2) Setup", TaskStatus.TODO, TaskPriority.HIGH);
        task(otherRecruit, LocalDate.of(2026, 12, 3), "Sales onboarding", TaskStatus.COMPLETED, TaskPriority.MEDIUM);

        issue(recruit, LocalDate.of(2026, 12, 2), "Draft issue secret", IssueStatus.DRAFT, IssueSeverity.LOW, null);
        issue(recruit, LocalDate.of(2026, 12, 3), "VPN timeout", IssueStatus.RESOLVED, IssueSeverity.CRITICAL, "Reset cert");

        feedback(recruit, LocalDate.of(2026, 12, 2), "Draft feedback secret", FeedbackStatus.DRAFT);
        feedback(recruit, LocalDate.of(2026, 12, 4), "Helpful buddy", FeedbackStatus.SUBMITTED);

        note(recruit, LocalDate.of(2026, 12, 2), "Private note secret", NoteStatus.PRIVATE, List.of("secret"));
        note(recruit, LocalDate.of(2026, 12, 5), "Shared note", NoteStatus.SHARED_WITH_MANAGER, List.of("backend", "tips"));
    }

    @Test
    void recruitExportExcludesDraftsByDefaultAndHonorsIncludeDraftsAndIncludeNotes() throws Exception {
        String token = login("rohan.rep@example.com");

        // Single-type TASKS omits Recruit column, excludes draft by default, neutralizes formula
        MvcResult tasksRes = mockMvc.perform(get("/api/reports/export")
                        .header("Authorization", "Bearer " + token)
                        .param("type", "TASKS")
                        .param("date_from", "2026-12-01")
                        .param("date_to", "2026-12-05")
                        // Recruit cannot widen scope
                        .param("recruit_id", otherRecruit.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", Matchers.containsString("text/csv")))
                .andExpect(header().string("Content-Disposition",
                        Matchers.containsString("onboarding-tasks-2026-12-01-to-2026-12-05.csv")))
                .andReturn();
        String tasksCsv = tasksRes.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(tasksCsv).startsWith("Date,Created By,Title,Category,Priority,Status,Due Date,Estimate (h),Time Spent (h),Tags,Checklist,Description\r\n");
        assertThat(tasksCsv).contains("'=SUM(A1:A2) Setup");
        assertThat(tasksCsv).doesNotContain("Draft task secret");
        assertThat(tasksCsv).doesNotContain("Sales onboarding");

        // COMBINED without include_notes excludes notes & drafts
        String combinedNoNotes = mockMvc.perform(get("/api/reports/export")
                        .header("Authorization", "Bearer " + token)
                        .param("type", "COMBINED"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertThat(combinedNoNotes).startsWith("Entry Type,Date,Recruit,Title / Subject,");
        assertThat(combinedNoNotes).contains("Task,2026-12-02");
        assertThat(combinedNoNotes).contains("Issue,2026-12-03");
        assertThat(combinedNoNotes).contains("Feedback,2026-12-04");
        assertThat(combinedNoNotes).doesNotContain("Shared note");
        assertThat(combinedNoNotes).doesNotContain("secret");

        // COMBINED with include_notes=true & include_drafts=true includes own drafts & private notes
        String combinedWithBoth = mockMvc.perform(get("/api/reports/export")
                        .header("Authorization", "Bearer " + token)
                        .param("type", "COMBINED")
                        .param("include_notes", "true")
                        .param("include_drafts", "true"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertThat(combinedWithBoth).contains("Draft task secret");
        assertThat(combinedWithBoth).contains("Draft issue secret");
        assertThat(combinedWithBoth).contains("Draft feedback secret");
        assertThat(combinedWithBoth).contains("Private note secret");
        assertThat(combinedWithBoth).contains("Shared note");
        assertThat(combinedWithBoth).contains("\"backend, tips\"");
    }

    @Test
    void managerAndAdminCannotExfiltrateDraftsOrOutOfScopeRecruits() throws Exception {
        String managerToken = login("maya.rep@example.com");

        // Manager passing include_drafts=true still never sees drafts or private notes
        String mgrCsv = mockMvc.perform(get("/api/reports/export")
                        .header("Authorization", "Bearer " + managerToken)
                        .param("type", "COMBINED")
                        .param("include_notes", "true")
                        .param("include_drafts", "true"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertThat(mgrCsv).contains("'=SUM(A1:A2) Setup");
        assertThat(mgrCsv).contains("VPN timeout");
        assertThat(mgrCsv).contains("Helpful buddy");
        assertThat(mgrCsv).contains("Shared note");
        assertThat(mgrCsv).doesNotContain("secret");
        assertThat(mgrCsv).doesNotContain("Sales onboarding");

        // Manager requesting unassigned recruit gets 403
        mockMvc.perform(get("/api/reports/export")
                        .header("Authorization", "Bearer " + managerToken)
                        .param("type", "TASKS")
                        .param("recruit_id", otherRecruit.getId().toString()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("RECRUIT_NOT_IN_SCOPE"));

        // Admin sees all recruits' published/shared entries, respects date_from/date_to, still no drafts
        String adminToken = login("admin@onboardingdiary.local", "Admin123!");
        String adminTasks = mockMvc.perform(get("/api/reports/export")
                        .header("Authorization", "Bearer " + adminToken)
                        .param("type", "TASKS")
                        .param("date_from", "2026-12-03")
                        .param("date_to", "2026-12-05")
                        .param("include_drafts", "true"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertThat(adminTasks).startsWith("Date,Assignee,Created By,Title,Category,Priority,Status,Due Date,Estimate (h),Time Spent (h),Tags,Checklist,Description\r\n");
        assertThat(adminTasks).contains("Sara Recruit,,Sales onboarding");
        assertThat(adminTasks).doesNotContain("Rohan Recruit");
        assertThat(adminTasks).doesNotContain("secret");

        // Admin ISSUES & FEEDBACK single-type reports
        String adminIssues = mockMvc.perform(get("/api/reports/export")
                        .header("Authorization", "Bearer " + adminToken)
                        .param("type", "ISSUES")
                        .param("recruit_id", recruit.getId().toString()))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertThat(adminIssues).contains("VPN timeout");
        assertThat(adminIssues).contains("Reset cert");
        assertThat(adminIssues).doesNotContain("secret");

        String adminFeedback = mockMvc.perform(get("/api/reports/export")
                        .header("Authorization", "Bearer " + adminToken)
                        .param("type", "FEEDBACK"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertThat(adminFeedback).contains("Helpful buddy");
        assertThat(adminFeedback).doesNotContain("secret");
    }

    @Test
    void validatesDateRangeFormatAndRoleAccess() throws Exception {
        String recruitToken = login("rohan.rep@example.com");
        mockMvc.perform(get("/api/reports/export")
                        .header("Authorization", "Bearer " + recruitToken)
                        .param("type", "TASKS")
                        .param("date_from", "2026-12-10")
                        .param("date_to", "2026-12-01"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_DATE_RANGE"));

        mockMvc.perform(get("/api/reports/export")
                        .header("Authorization", "Bearer " + recruitToken)
                        .param("type", "TASKS")
                        .param("format", "PDF"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("UNSUPPORTED_FORMAT"));

        String pendingToken = login("pending.rep@example.com");
        mockMvc.perform(get("/api/reports/export")
                        .header("Authorization", "Bearer " + pendingToken)
                        .param("type", "TASKS"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/reports/export").param("type", "TASKS"))
                .andExpect(status().isUnauthorized());
    }

    private void stamp(Task task, User recruit, LocalDate date) {
        task.setCreator(recruit);
        task.setAssignee(recruit);
        task.setEntryDate(date);
        task.setDepartment(recruit.getDepartment());
        task.setManager(recruit.getManager());
    }

    private void stamp(OwnedDiaryEntry entry, User owner, LocalDate date) {
        entry.setOwner(owner);
        entry.setEntryDate(date);
        entry.setDepartment(owner.getDepartment());
        entry.setManager(owner.getManager());
    }

    private void task(User owner, LocalDate date, String title, TaskStatus status, TaskPriority priority) {
        Task task = new Task();
        stamp(task, owner, date);
        task.setTitle(title);
        task.setDescription(title + " desc");
        task.setCategory(category);
        task.setStatus(status);
        task.setPriority(priority);
        taskRepository.saveAndFlush(task);
    }

    private void issue(
            User owner, LocalDate date, String title, IssueStatus status, IssueSeverity severity, String notes
    ) {
        Issue issue = new Issue();
        stamp(issue, owner, date);
        issue.setTitle(title);
        issue.setDescription(title + " desc");
        issue.setStatus(status);
        issue.setSeverity(severity);
        issue.setResolutionNotes(notes);
        issueRepository.saveAndFlush(issue);
    }

    private void feedback(User owner, LocalDate date, String subject, FeedbackStatus status) {
        Feedback feedback = new Feedback();
        stamp(feedback, owner, date);
        feedback.setSubject(subject);
        feedback.setDetails(subject + " details");
        feedback.setType(FeedbackType.values()[0]);
        feedback.setStatus(status);
        feedbackRepository.saveAndFlush(feedback);
    }

    private void note(User owner, LocalDate date, String title, NoteStatus status, List<String> tags) {
        AdditionalNote note = new AdditionalNote();
        stamp(note, owner, date);
        note.setTitle(title);
        note.setContent(title + " content");
        note.setStatus(status);
        note.setTags(new LinkedHashSet<>(tags));
        noteRepository.saveAndFlush(note);
    }

    private User createUser(String name, String email, UserRole role, Department department, User userManager) {
        User user = new User();
        user.setName(name);
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode("Password123!"));
        user.setRole(role);
        user.setAccountStatus(AccountStatus.ACTIVE);
        user.setDepartment(department);
        user.setManager(userManager);
        user.setTokensValidAfter(Instant.now().minusSeconds(60));
        return userRepository.saveAndFlush(user);
    }

    private String login(String email) throws Exception {
        return login(email, "Password123!");
    }

    private String login(String email, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("token").asText();
    }
}
