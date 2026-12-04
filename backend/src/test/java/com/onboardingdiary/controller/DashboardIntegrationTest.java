package com.onboardingdiary.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.onboardingdiary.config.BusinessTime;
import com.onboardingdiary.domain.AccountStatus;
import com.onboardingdiary.domain.AdditionalNote;
import com.onboardingdiary.domain.AdminNotificationType;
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
import com.onboardingdiary.service.AdminNotificationService;
import java.time.Instant;
import java.time.LocalDate;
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
class DashboardIntegrationTest {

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
    @Autowired
    private BusinessTime businessTime;
    @Autowired
    private AdminNotificationService notificationService;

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

        manager = createUser("Maya Manager", "maya.dash@example.com", UserRole.MANAGER, engineering, null);
        otherManager = createUser("Omar Manager", "omar.dash@example.com", UserRole.MANAGER, otherDepartment, null);
        recruit = createUser("Rohan Recruit", "rohan.dash@example.com", UserRole.RECRUIT, engineering, manager);
        otherRecruit = createUser("Sara Recruit", "sara.dash@example.com", UserRole.RECRUIT, otherDepartment, otherManager);
        createUser("Pending One", "pending1.dash@example.com", UserRole.PENDING, null, null);
        createUser("Pending Two", "pending2.dash@example.com", UserRole.PENDING, null, null);
        createUser("Unverified One", "unverified.dash@example.com", UserRole.EMAIL_VERIFICATION, null, null);

        LocalDate yesterday = businessTime.today().minusDays(1);
        task(recruit, "Secret draft task", TaskStatus.DRAFT, TaskPriority.HIGH, yesterday);
        task(recruit, "Set up laptop", TaskStatus.TODO, TaskPriority.HIGH, yesterday);
        task(recruit, "Read handbook", TaskStatus.BLOCKED, TaskPriority.LOW, businessTime.today());
        task(recruit, "Meet the team", TaskStatus.COMPLETED, TaskPriority.MEDIUM, yesterday);
        task(otherRecruit, "Sales training", TaskStatus.COMPLETED, TaskPriority.HIGH);

        issue(recruit, "Secret draft issue", IssueStatus.DRAFT, IssueSeverity.CRITICAL);
        issue(recruit, "VPN down", IssueStatus.OPEN, IssueSeverity.CRITICAL);
        issue(recruit, "Slow build", IssueStatus.IN_PROGRESS, IssueSeverity.LOW);
        issue(recruit, "Missing badge", IssueStatus.RESOLVED, IssueSeverity.HIGH);

        feedback(recruit, "Secret draft feedback", FeedbackStatus.DRAFT);
        feedback(recruit, "Great onboarding", FeedbackStatus.SUBMITTED);

        note(recruit, "Secret private note", NoteStatus.PRIVATE);
        note(recruit, "Shared reflections", NoteStatus.SHARED_WITH_MANAGER);
        note(otherRecruit, "Other shared note", NoteStatus.CLOSED);
    }

    @Test
    void recruitDashboardShowsOwnCountsDraftsBreakdownsAndRecentEntries() throws Exception {
        String token = login("rohan.dash@example.com");
        mockMvc.perform(get("/api/dashboard")
                        .header("Authorization", "Bearer " + token)
                        // Recruit cannot widen scope through filters
                        .param("recruit_id", otherRecruit.getId().toString())
                        .param("department_id", otherDepartment.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tasks.total").value(3))
                .andExpect(jsonPath("$.tasks.completed").value(1))
                .andExpect(jsonPath("$.tasks.completionPercent").value(33))
                .andExpect(jsonPath("$.tasks.drafts").value(1))
                .andExpect(jsonPath("$.tasks.blocked").value(1))
                .andExpect(jsonPath("$.tasks.overdue").value(1))
                .andExpect(jsonPath("$.tasks.byPriority.HIGH").value(1))
                .andExpect(jsonPath("$.tasks.byPriority.MEDIUM").value(1))
                .andExpect(jsonPath("$.tasks.byPriority.LOW").value(1))
                .andExpect(jsonPath("$.tasks.blockedByPriority.HIGH").value(0))
                .andExpect(jsonPath("$.tasks.blockedByPriority.MEDIUM").value(0))
                .andExpect(jsonPath("$.tasks.blockedByPriority.LOW").value(1))
                .andExpect(jsonPath("$.issues.total").value(3))
                .andExpect(jsonPath("$.issues.open").value(2))
                .andExpect(jsonPath("$.issues.drafts").value(1))
                .andExpect(jsonPath("$.issues.openBySeverity.CRITICAL").value(1))
                .andExpect(jsonPath("$.issues.openBySeverity.HIGH").value(0))
                .andExpect(jsonPath("$.issues.openBySeverity.MEDIUM").value(0))
                .andExpect(jsonPath("$.issues.openBySeverity.LOW").value(1))
                .andExpect(jsonPath("$.feedback.total").value(1))
                .andExpect(jsonPath("$.feedback.drafts").value(1))
                .andExpect(jsonPath("$.notes.total").value(1))
                .andExpect(jsonPath("$.notes.drafts").value(1))
                .andExpect(jsonPath("$.system").value(Matchers.nullValue()))
                // 12 own entries are capped to 10 and include the Recruit's own drafts
                .andExpect(jsonPath("$.recentEntries.length()").value(10))
                .andExpect(jsonPath("$.recentEntries[0].title").value("Shared reflections"))
                .andExpect(jsonPath("$.recentEntries[0].entryType").value("NOTE"))
                .andExpect(jsonPath("$.recentEntries[*].recruitName",
                        Matchers.everyItem(Matchers.is("Rohan Recruit"))));
    }

    @Test
    void recruitWithNoTasksGetsZeroCompletionWithoutDivisionError() throws Exception {
        createUser("Empty Recruit", "empty.dash@example.com", UserRole.RECRUIT, engineering, manager);
        String token = login("empty.dash@example.com");
        mockMvc.perform(get("/api/dashboard").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tasks.total").value(0))
                .andExpect(jsonPath("$.tasks.completionPercent").value(0))
                .andExpect(jsonPath("$.tasks.byPriority.HIGH").value(0))
                .andExpect(jsonPath("$.issues.open").value(0))
                .andExpect(jsonPath("$.recentEntries.length()").value(0));
    }

    @Test
    void managerDashboardExcludesDraftsAndPrivateAndRejectsUnassignedRecruitFilter() throws Exception {
        String token = login("maya.dash@example.com");
        mockMvc.perform(get("/api/dashboard").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tasks.total").value(3))
                .andExpect(jsonPath("$.tasks.completed").value(1))
                .andExpect(jsonPath("$.tasks.drafts").value(0))
                .andExpect(jsonPath("$.tasks.byPriority.HIGH").value(1))
                .andExpect(jsonPath("$.issues.total").value(3))
                .andExpect(jsonPath("$.issues.open").value(2))
                .andExpect(jsonPath("$.issues.drafts").value(0))
                .andExpect(jsonPath("$.feedback.total").value(1))
                .andExpect(jsonPath("$.feedback.drafts").value(0))
                .andExpect(jsonPath("$.notes.total").value(1))
                .andExpect(jsonPath("$.notes.drafts").value(0))
                .andExpect(jsonPath("$.system").value(Matchers.nullValue()))
                .andExpect(jsonPath("$.recentEntries.length()").value(8))
                .andExpect(jsonPath("$.recentEntries[*].title",
                        Matchers.everyItem(Matchers.not(Matchers.startsWith("Secret")))));

        mockMvc.perform(get("/api/dashboard")
                        .header("Authorization", "Bearer " + token)
                        .param("recruit_id", recruit.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tasks.total").value(3));

        mockMvc.perform(get("/api/dashboard")
                        .header("Authorization", "Bearer " + token)
                        .param("recruit_id", otherRecruit.getId().toString()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("RECRUIT_NOT_IN_SCOPE"))
                .andExpect(jsonPath("$.error.message").value("You can only view the dashboard for recruits you manage."));
    }

    @Test
    void adminDashboardShowsOrgWideCountsFiltersAndPendingUsers() throws Exception {
        notificationService.recordSafely(AdminNotificationType.EMAIL_DELIVERY_FAILURE, "Dashboard test notification");
        long unacknowledged = notificationService.countUnacknowledged();
        String token = login("admin@onboardingdiary.local", "Admin123!");
        mockMvc.perform(get("/api/dashboard").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tasks.total").value(4))
                .andExpect(jsonPath("$.tasks.completed").value(2))
                .andExpect(jsonPath("$.tasks.completionPercent").value(50))
                .andExpect(jsonPath("$.tasks.byPriority.HIGH").value(2))
                .andExpect(jsonPath("$.tasks.blocked").value(1))
                .andExpect(jsonPath("$.tasks.overdue").value(1))
                .andExpect(jsonPath("$.notes.total").value(2))
                .andExpect(jsonPath("$.system.pendingAccounts").value(2))
                .andExpect(jsonPath("$.system.awaitingEmailVerification").value(1))
                .andExpect(jsonPath("$.system.unacknowledgedNotifications").value(unacknowledged))
                .andExpect(jsonPath("$.recentEntries.length()").value(10))
                .andExpect(jsonPath("$.recentEntries[*].title",
                        Matchers.everyItem(Matchers.not(Matchers.startsWith("Secret")))));

        mockMvc.perform(get("/api/dashboard")
                        .header("Authorization", "Bearer " + token)
                        .param("department_id", otherDepartment.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tasks.total").value(1))
                .andExpect(jsonPath("$.tasks.completionPercent").value(100))
                .andExpect(jsonPath("$.issues.total").value(0))
                .andExpect(jsonPath("$.notes.total").value(1))
                .andExpect(jsonPath("$.recentEntries.length()").value(2))
                .andExpect(jsonPath("$.tasks.blocked").value(0))
                .andExpect(jsonPath("$.tasks.overdue").value(0))
                .andExpect(jsonPath("$.system.pendingAccounts").value(2))
                .andExpect(jsonPath("$.system.awaitingEmailVerification").value(1))
                .andExpect(jsonPath("$.system.unacknowledgedNotifications").value(unacknowledged));

        mockMvc.perform(get("/api/dashboard")
                        .header("Authorization", "Bearer " + token)
                        .param("recruit_id", recruit.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tasks.total").value(3))
                .andExpect(jsonPath("$.tasks.blocked").value(1))
                .andExpect(jsonPath("$.tasks.overdue").value(1))
                .andExpect(jsonPath("$.issues.open").value(2))
                .andExpect(jsonPath("$.system.pendingAccounts").value(2));
    }

    @Test
    void pendingAndUnauthenticatedUsersCannotAccessDashboard() throws Exception {
        String token = login("pending1.dash@example.com");
        mockMvc.perform(get("/api/dashboard").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/dashboard"))
                .andExpect(status().isUnauthorized());
        String adminToken = login("admin@onboardingdiary.local", "Admin123!");
        mockMvc.perform(get("/api/dashboard")
                        .header("Authorization", "Bearer " + adminToken)
                        .param("recruit_id", "not-a-uuid"))
                .andExpect(status().isBadRequest());
    }

    private void stamp(Task task, User recruit) {
        task.setCreator(recruit);
        task.setAssignee(recruit);
        task.setEntryDate(LocalDate.of(2026, 12, 1));
        task.setDepartment(recruit.getDepartment());
        task.setManager(recruit.getManager());
    }

    private void stamp(OwnedDiaryEntry entry, User owner) {
        entry.setOwner(owner);
        entry.setEntryDate(LocalDate.of(2026, 12, 1));
        entry.setDepartment(owner.getDepartment());
        entry.setManager(owner.getManager());
    }

    private void task(User owner, String title, TaskStatus status, TaskPriority priority) {
        task(owner, title, status, priority, null);
    }

    private void task(User owner, String title, TaskStatus status, TaskPriority priority, LocalDate dueDate) {
        Task task = new Task();
        task.setDueDate(dueDate);
        stamp(task, owner);
        task.setTitle(title);
        task.setDescription(title + " description");
        task.setCategory(category);
        task.setStatus(status);
        task.setPriority(priority);
        taskRepository.saveAndFlush(task);
    }

    private void issue(User owner, String title, IssueStatus status, IssueSeverity severity) {
        Issue issue = new Issue();
        stamp(issue, owner);
        issue.setTitle(title);
        issue.setDescription(title + " description");
        issue.setStatus(status);
        issue.setSeverity(severity);
        if (status == IssueStatus.RESOLVED) {
            issue.setResolutionNotes("Fixed");
        }
        issueRepository.saveAndFlush(issue);
    }

    private void feedback(User owner, String subject, FeedbackStatus status) {
        Feedback feedback = new Feedback();
        stamp(feedback, owner);
        feedback.setSubject(subject);
        feedback.setDetails(subject + " details");
        feedback.setType(FeedbackType.values()[0]);
        feedback.setStatus(status);
        feedbackRepository.saveAndFlush(feedback);
    }

    private void note(User owner, String title, NoteStatus status) {
        AdditionalNote note = new AdditionalNote();
        stamp(note, owner);
        note.setTitle(title);
        note.setContent(title + " content");
        note.setStatus(status);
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
