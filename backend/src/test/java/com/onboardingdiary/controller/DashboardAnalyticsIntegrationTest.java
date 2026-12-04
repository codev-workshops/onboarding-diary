package com.onboardingdiary.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.onboardingdiary.config.BusinessTime;
import com.onboardingdiary.domain.AccountStatus;
import com.onboardingdiary.domain.Department;
import com.onboardingdiary.domain.Issue;
import com.onboardingdiary.domain.IssueSeverity;
import com.onboardingdiary.domain.IssueStatus;
import com.onboardingdiary.domain.Task;
import com.onboardingdiary.domain.TaskCategory;
import com.onboardingdiary.domain.TaskPriority;
import com.onboardingdiary.domain.TaskStatus;
import com.onboardingdiary.domain.User;
import com.onboardingdiary.domain.UserRole;
import com.onboardingdiary.repository.DepartmentRepository;
import com.onboardingdiary.repository.IssueRepository;
import com.onboardingdiary.repository.TaskCategoryRepository;
import com.onboardingdiary.repository.TaskRepository;
import com.onboardingdiary.repository.UserRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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
class DashboardAnalyticsIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private TaskCategoryRepository taskCategoryRepository;
    @Autowired private TaskRepository taskRepository;
    @Autowired private IssueRepository issueRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private BusinessTime businessTime;

    private String adminToken;
    private String managerToken;
    private String recruitToken;
    private Department deptA;
    private Department deptB;
    private User managerA;
    private User recruitA;
    private User recruitB;

    @BeforeEach
    void setUp() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        List<Department> activeDepts = departmentRepository.findByActiveTrueOrderByNameAsc();
        deptA = activeDepts.get(0);
        deptB = activeDepts.get(1);

        User admin = createUser("admin-ana-" + suffix + "@example.com", "Admin Ana", UserRole.ADMIN, null, null);
        managerA = createUser("mgr-ana-" + suffix + "@example.com", "Mgr Ana", UserRole.MANAGER, deptA, null);
        User managerB = createUser("mgrb-ana-" + suffix + "@example.com", "Mgr B", UserRole.MANAGER, deptB, null);
        recruitA = createUser("rec-ana-" + suffix + "@example.com", "Recruit Ana", UserRole.RECRUIT, deptA, managerA);
        recruitB = createUser("recb-ana-" + suffix + "@example.com", "Recruit B", UserRole.RECRUIT, deptB, managerB);

        adminToken = login(admin.getEmail());
        managerToken = login(managerA.getEmail());
        recruitToken = login(recruitA.getEmail());
    }

    @Test
    void trendsReturnVelocityIssueSeriesAverageDaysAndEnforceLimits() throws Exception {
        TaskCategory cat = taskCategoryRepository.findByActiveTrueOrderByNameAsc().get(0);
        LocalDate today = businessTime.today();
        Instant twoDaysAgo = businessTime.now().minus(2, ChronoUnit.DAYS);
        Instant oneDayAgo = businessTime.now().minus(1, ChronoUnit.DAYS);

        // Completed task 2 days ago
        Task completed = new Task();
        completed.setCreator(recruitA);
        completed.setAssignee(recruitA);
        completed.setDepartment(deptA);
        completed.setManager(managerA);
        completed.setCategory(cat);
        completed.setEntryDate(today.minusDays(2));
        completed.setTitle("Completed task");
        completed.setDescription("Done");
        completed.setPriority(TaskPriority.MEDIUM);
        completed.setStatus(TaskStatus.COMPLETED);
        completed.setCompletedAt(twoDaysAgo);
        taskRepository.save(completed);

        // Draft task must NEVER appear in analytics even for Recruit
        Task draft = new Task();
        draft.setCreator(recruitA);
        draft.setAssignee(recruitA);
        draft.setDepartment(deptA);
        draft.setManager(managerA);
        draft.setCategory(cat);
        draft.setEntryDate(today);
        draft.setTitle("Draft task");
        draft.setDescription("Hidden");
        draft.setPriority(TaskPriority.LOW);
        draft.setStatus(TaskStatus.DRAFT);
        taskRepository.save(draft);

        // Issue published 3 days ago, resolved 1 day ago => 2.0 days to resolve
        Issue resolvedIssue = new Issue();
        resolvedIssue.setOwner(recruitA);
        resolvedIssue.setDepartment(deptA);
        resolvedIssue.setManager(managerA);
        resolvedIssue.setEntryDate(today.minusDays(3));
        resolvedIssue.setTitle("Resolved issue");
        resolvedIssue.setDescription("Fixed");
        resolvedIssue.setSeverity(IssueSeverity.HIGH);
        resolvedIssue.setStatus(IssueStatus.RESOLVED);
        resolvedIssue.setPublishedAt(businessTime.now().minus(3, ChronoUnit.DAYS));
        resolvedIssue.setResolvedAt(oneDayAgo);
        issueRepository.save(resolvedIssue);

        // Custom 10-day DAY trend for recruitA
        MvcResult res = mockMvc.perform(get("/api/dashboard/trends")
                        .header("Authorization", "Bearer " + recruitToken)
                        .param("granularity", "DAY")
                        .param("date_from", today.minusDays(9).toString())
                        .param("date_to", today.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.granularity").value("DAY"))
                .andExpect(jsonPath("$.range").value("CUSTOM"))
                .andExpect(jsonPath("$.taskCompletion.length()").value(10))
                .andExpect(jsonPath("$.issueTrend.length()").value(10))
                .andExpect(jsonPath("$.averageDaysToResolve").value(2.0))
                .andExpect(jsonPath("$.resolvedIssuesInRange").value(1))
                .andReturn();

        JsonNode body = objectMapper.readTree(res.getResponse().getContentAsString());
        long totalCreated = 0;
        long totalCompleted = 0;
        for (JsonNode p : body.get("taskCompletion")) {
            totalCreated += p.get("createdCount").asLong();
            totalCompleted += p.get("completedCount").asLong();
        }
        assertThat(totalCreated).isGreaterThanOrEqualTo(1);
        assertThat(totalCompleted).isEqualTo(1);
        // Last day (today) is partial
        assertThat(body.get("taskCompletion").get(9).get("partial").asBoolean()).isTrue();

        // Default LAST_12_MONTHS with DAY granularity exceeds 92-day limit -> 400 TREND_RANGE_TOO_LARGE
        mockMvc.perform(get("/api/dashboard/trends")
                        .header("Authorization", "Bearer " + recruitToken)
                        .param("granularity", "DAY"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("TREND_RANGE_TOO_LARGE"));

        // Default LAST_12_MONTHS with WEEK succeeds
        mockMvc.perform(get("/api/dashboard/trends")
                        .header("Authorization", "Bearer " + recruitToken)
                        .param("granularity", "WEEK"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.range").value("LAST_12_MONTHS"));

        // ALL_TIME with MONTH succeeds
        mockMvc.perform(get("/api/dashboard/trends")
                        .header("Authorization", "Bearer " + recruitToken)
                        .param("granularity", "MONTH")
                        .param("range", "ALL_TIME"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.range").value("ALL_TIME"));

        // Manager cannot view out-of-scope recruitB
        mockMvc.perform(get("/api/dashboard/trends")
                        .header("Authorization", "Bearer " + managerToken)
                        .param("recruit_id", recruitB.getId().toString()))
                .andExpect(status().isForbidden());
    }

    @Test
    void categoriesFoldTop10PlusOtherAndReturnFullBreakdownWithoutLimit() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        List<TaskCategory> createdCategories = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            TaskCategory c = new TaskCategory();
            c.setCode("CAT" + suffix + i);
            c.setName("Analytics Cat " + String.format("%02d", i) + " " + suffix);
            c.setActive(true);
            c = taskCategoryRepository.save(c);
            createdCategories.add(c);

            // Give earlier categories higher task counts so ordering is deterministic
            int count = (i < 10) ? (12 - i) : 1;
            for (int t = 0; t < count; t++) {
                Task task = new Task();
                task.setCreator(recruitA);
                task.setAssignee(recruitA);
                task.setDepartment(deptA);
                task.setManager(managerA);
                task.setCategory(c);
                task.setEntryDate(businessTime.today());
                task.setTitle("Task " + i + "-" + t);
                task.setDescription("Desc");
                task.setPriority(TaskPriority.MEDIUM);
                task.setStatus(t == 0 ? TaskStatus.COMPLETED : TaskStatus.TODO);
                taskRepository.save(task);
            }
        }
        // Draft task in category 0 should NOT be counted
        Task draft = new Task();
        draft.setCreator(recruitA);
        draft.setAssignee(recruitA);
        draft.setDepartment(deptA);
        draft.setManager(managerA);
        draft.setCategory(createdCategories.get(0));
        draft.setEntryDate(businessTime.today());
        draft.setTitle("Draft excluded");
        draft.setDescription("Desc");
        draft.setPriority(TaskPriority.LOW);
        draft.setStatus(TaskStatus.DRAFT);
        taskRepository.save(draft);

        // limit=10 -> 10 categories + 1 "Other" row = 11 items
        mockMvc.perform(get("/api/dashboard/categories")
                        .header("Authorization", "Bearer " + recruitToken)
                        .param("limit", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCategories").value(12))
                .andExpect(jsonPath("$.items.length()").value(11))
                .andExpect(jsonPath("$.items[10].categoryName").value("Other"))
                .andExpect(jsonPath("$.items[10].other").value(true))
                .andExpect(jsonPath("$.items[10].total").value(2));

        // No limit -> all 12 categories
        mockMvc.perform(get("/api/dashboard/categories")
                        .header("Authorization", "Bearer " + recruitToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(12))
                .andExpect(jsonPath("$.items[0].scope").value("Global"));
    }

    @Test
    void overdueBucketsMatchDashboardOverdueCounterAndHandleBoundaries() throws Exception {
        TaskCategory cat = taskCategoryRepository.findByActiveTrueOrderByNameAsc().get(0);
        LocalDate today = businessTime.today();

        // Create overdue tasks at boundary days: 1, 14, 15, 30, 31, 45
        int[] overdueDays = {1, 14, 15, 30, 31, 45};
        for (int d : overdueDays) {
            Task task = new Task();
            task.setCreator(recruitA);
            task.setAssignee(recruitA);
            task.setDepartment(deptA);
            task.setManager(managerA);
            task.setCategory(cat);
            task.setEntryDate(today.minusDays(d + 1));
            task.setDueDate(today.minusDays(d));
            task.setTitle("Overdue " + d);
            task.setDescription("Desc");
            task.setPriority(TaskPriority.HIGH);
            task.setStatus(TaskStatus.IN_PROGRESS);
            taskRepository.save(task);
        }

        // Completed task with past due date -> NOT overdue
        Task completedPastDue = new Task();
        completedPastDue.setCreator(recruitA);
        completedPastDue.setAssignee(recruitA);
        completedPastDue.setDepartment(deptA);
        completedPastDue.setManager(managerA);
        completedPastDue.setCategory(cat);
        completedPastDue.setEntryDate(today.minusDays(10));
        completedPastDue.setDueDate(today.minusDays(5));
        completedPastDue.setTitle("Completed past due");
        completedPastDue.setDescription("Desc");
        completedPastDue.setPriority(TaskPriority.LOW);
        completedPastDue.setStatus(TaskStatus.COMPLETED);
        taskRepository.save(completedPastDue);

        // Task due today -> NOT overdue
        Task dueToday = new Task();
        dueToday.setCreator(recruitA);
        dueToday.setAssignee(recruitA);
        dueToday.setDepartment(deptA);
        dueToday.setManager(managerA);
        dueToday.setCategory(cat);
        dueToday.setEntryDate(today);
        dueToday.setDueDate(today);
        dueToday.setTitle("Due today");
        dueToday.setDescription("Desc");
        dueToday.setPriority(TaskPriority.MEDIUM);
        dueToday.setStatus(TaskStatus.TODO);
        taskRepository.save(dueToday);

        MvcResult dashRes = mockMvc.perform(get("/api/dashboard")
                        .header("Authorization", "Bearer " + adminToken)
                        .param("recruit_id", recruitA.getId().toString()))
                .andExpect(status().isOk())
                .andReturn();
        long dashboardOverdue = objectMapper.readTree(dashRes.getResponse().getContentAsString())
                .path("tasks").path("overdue").asLong();

        MvcResult bucketsRes = mockMvc.perform(get("/api/dashboard/overdue-buckets")
                        .header("Authorization", "Bearer " + adminToken)
                        .param("recruit_id", recruitA.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.buckets.length()").value(16))
                .andExpect(jsonPath("$.totalOverdue").value(6))
                .andExpect(jsonPath("$.buckets[0].key").value("1"))
                .andExpect(jsonPath("$.buckets[0].count").value(1))
                .andExpect(jsonPath("$.buckets[13].key").value("14"))
                .andExpect(jsonPath("$.buckets[13].count").value(1))
                .andExpect(jsonPath("$.buckets[14].key").value("15-30"))
                .andExpect(jsonPath("$.buckets[14].count").value(2))
                .andExpect(jsonPath("$.buckets[15].key").value("31+"))
                .andExpect(jsonPath("$.buckets[15].count").value(2))
                .andReturn();

        JsonNode bucketsBody = objectMapper.readTree(bucketsRes.getResponse().getContentAsString());
        long bucketSum = 0;
        for (JsonNode b : bucketsBody.get("buckets")) {
            bucketSum += b.get("count").asLong();
        }
        assertThat(bucketSum).isEqualTo(dashboardOverdue);
    }

    private User createUser(String email, String name, UserRole role, Department dept, User manager) {
        User u = new User();
        u.setEmail(email);
        u.setName(name);
        u.setPasswordHash(passwordEncoder.encode("Password123!"));
        u.setRole(role);
        u.setAccountStatus(AccountStatus.ACTIVE);
        u.setDepartment(dept);
        u.setManager(manager);
        return userRepository.save(u);
    }

    private String login(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email,
                                "password", "Password123!"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("token").asText();
    }
}
