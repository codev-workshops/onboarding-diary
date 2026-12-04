package com.onboardingdiary.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.onboardingdiary.domain.AccountStatus;
import com.onboardingdiary.domain.Department;
import com.onboardingdiary.domain.TaskCategory;
import com.onboardingdiary.domain.User;
import com.onboardingdiary.domain.UserRole;
import com.onboardingdiary.repository.DepartmentRepository;
import com.onboardingdiary.repository.TaskCategoryRepository;
import com.onboardingdiary.repository.UserRepository;
import java.time.Instant;
import java.time.LocalDate;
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

/**
 * Cross-feature V3 release regression test (V3QA-01):
 * AUTO checklist -> recruit activation & recruit_since -> checklist tasks -> tags -> time entry ->
 * task completion & issue resolution timestamps -> global search -> dashboard tag cloud & analytics ->
 * Progress Summary, Team Rollup, Open Risks, Feedback Themes & CSV exports.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class V3ReleaseRegressionIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private TaskCategoryRepository taskCategoryRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    private String adminToken;
    private String managerToken;
    private UUID managerId;
    private Department department;
    private TaskCategory category;

    @BeforeEach
    void setUp() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        department = departmentRepository.findByCode("ENGINEERING").orElseThrow();
        category = taskCategoryRepository.findAll().stream()
                .filter(c -> c.isActive() && (c.getDepartment() == null
                        || c.getDepartment().getId().equals(department.getId())))
                .findFirst()
                .orElseThrow();

        User admin = new User();
        admin.setName("V3 Admin " + suffix);
        admin.setEmail("v3admin-" + suffix + "@example.com");
        admin.setPasswordHash(passwordEncoder.encode("StrongPass1!"));
        admin.setRole(UserRole.ADMIN);
        admin.setAccountStatus(AccountStatus.ACTIVE);
        admin.setEmailVerifiedAt(Instant.now());
        userRepository.save(admin);

        User manager = new User();
        manager.setName("V3 Manager " + suffix);
        manager.setEmail("v3mgr-" + suffix + "@example.com");
        manager.setPasswordHash(passwordEncoder.encode("StrongPass1!"));
        manager.setRole(UserRole.MANAGER);
        manager.setDepartment(department);
        manager.setAccountStatus(AccountStatus.ACTIVE);
        manager.setEmailVerifiedAt(Instant.now());
        manager = userRepository.save(manager);
        managerId = manager.getId();

        adminToken = login(admin.getEmail(), "StrongPass1!");
        managerToken = login(manager.getEmail(), "StrongPass1!");
    }

    @Test
    void fullV3CrossFeatureJourneyWorksEndToEnd() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String uniqueToken = "v3journey" + suffix;

        // 1. Admin creates an AUTO enabled checklist for Engineering
        MvcResult clResult = mockMvc.perform(post("/api/checklists")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "V3 Auto Checklist " + suffix,
                                "description", "Core onboarding items",
                                "departmentId", department.getId(),
                                "creationMode", "AUTO",
                                "enabled", true,
                                "items", List.of(
                                        Map.of(
                                                "title", "Setup Workstation " + uniqueToken,
                                                "description", "Install JDK and IDE",
                                                "categoryId", category.getId(),
                                                "priority", "HIGH",
                                                "estimateHours", 2.0,
                                                "dueInDays", 3,
                                                "sortOrder", 0
                                        ),
                                        Map.of(
                                                "title", "Read Security Handbook " + uniqueToken,
                                                "description", "Review security policies",
                                                "categoryId", category.getId(),
                                                "priority", "MEDIUM",
                                                "estimateHours", 1.5,
                                                "dueInDays", 5,
                                                "sortOrder", 1
                                        )
                                )
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        UUID checklistId = UUID.fromString(objectMapper.readTree(clResult.getResponse().getContentAsString()).get("id").asText());

        // 2. Recruit signs up as PENDING, then Admin activates with department + manager
        String recruitEmail = "v3recruit-" + suffix + "@example.com";
        mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "V3 Recruit " + suffix,
                                "email", recruitEmail,
                                "password", "StrongPass1!"
                        ))))
                .andExpect(status().isCreated());

        User recruit = userRepository.findByEmailIgnoreCase(recruitEmail).orElseThrow();
        mockMvc.perform(patch("/api/admin/users/{id}", recruit.getId())
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "role", "RECRUIT",
                                "departmentId", department.getId(),
                                "managerId", managerId,
                                "version", recruit.getVersion()
                        ))))
                .andExpect(status().isOk());

        assertThat(userRepository.findById(recruit.getId()).orElseThrow().getRecruitSince()).isNotNull();

        String recruitToken = login(recruitEmail, "StrongPass1!");

        // 3. Verify AUTO checklist generated the 2 tasks for the recruit
        MvcResult tasksRes = mockMvc.perform(get("/api/tasks")
                        .param("checklist_id", checklistId.toString())
                        .header("Authorization", "Bearer " + recruitToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andReturn();
        JsonNode tasksJson = objectMapper.readTree(tasksRes.getResponse().getContentAsString()).get("content");
        UUID firstTaskId = UUID.fromString(tasksJson.get(0).get("id").asText());

        // 4. Manager tags the checklist task, Recruit logs 90 min (1.5h) and completes it
        long version = tasksJson.get(0).get("version").asLong();
        MvcResult tagRes = mockMvc.perform(patch("/api/tasks/{id}", firstTaskId)
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "tags", List.of("v3-setup", uniqueToken),
                                "version", version
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tags.length()").value(2))
                .andReturn();
        version = objectMapper.readTree(tagRes.getResponse().getContentAsString()).get("version").asLong();

        mockMvc.perform(post("/api/tasks/{id}/time-entries", firstTaskId)
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "entryDate", LocalDate.now().toString(),
                                "minutes", 90,
                                "note", "Installed tools"
                        ))))
                .andExpect(status().isCreated());

        MvcResult inProgRes = mockMvc.perform(patch("/api/tasks/{id}", firstTaskId)
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "IN_PROGRESS", "version", version))))
                .andExpect(status().isOk())
                .andReturn();
        version = objectMapper.readTree(inProgRes.getResponse().getContentAsString()).get("version").asLong();

        mockMvc.perform(patch("/api/tasks/{id}", firstTaskId)
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "COMPLETED", "version", version))))
                .andExpect(status().isOk());

        // 5. Recruit creates & publishes a HIGH open issue with a tag and a positive feedback
        MvcResult issueCreate = mockMvc.perform(post("/api/issues")
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "entryDate", LocalDate.now().toString(),
                                "title", "VPN Access Pending " + uniqueToken,
                                "description", "Waiting on IT approval",
                                "severity", "HIGH",
                                "tags", List.of(uniqueToken)
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode issueNode = objectMapper.readTree(issueCreate.getResponse().getContentAsString());
        mockMvc.perform(patch("/api/issues/{id}", issueNode.get("id").asText())
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "status", "OPEN",
                                "version", issueNode.get("version").asLong()
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OPEN"));

        MvcResult fbCreate = mockMvc.perform(post("/api/feedback")
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "entryDate", LocalDate.now().toString(),
                                "type", "POSITIVE",
                                "subject", "Helpful buddy " + uniqueToken,
                                "details", "Great first week"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode fbNode = objectMapper.readTree(fbCreate.getResponse().getContentAsString());
        mockMvc.perform(patch("/api/feedback/{id}", fbNode.get("id").asText())
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "status", "SUBMITTED",
                                "version", fbNode.get("version").asLong()
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"));

        // 6. Global Search finds task, issue, and feedback
        mockMvc.perform(get("/api/search")
                        .param("q", uniqueToken)
                        .header("Authorization", "Bearer " + recruitToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.counts.tasks").value(2))
                .andExpect(jsonPath("$.counts.issues").value(1))
                .andExpect(jsonPath("$.counts.feedback").value(1));

        // 7. Dashboard Tag Cloud, Analytics Charts, and Checklist Progress
        mockMvc.perform(get("/api/dashboard/tags")
                        .header("Authorization", "Bearer " + recruitToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].tag").isNotEmpty());

        mockMvc.perform(get("/api/dashboard/categories")
                        .header("Authorization", "Bearer " + recruitToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)));

        mockMvc.perform(get("/api/dashboard/trends")
                        .param("granularity", "MONTH")
                        .header("Authorization", "Bearer " + recruitToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.taskCompletion").isArray())
                .andExpect(jsonPath("$.issueTrend").isArray());

        mockMvc.perform(get("/api/dashboard/overdue-buckets")
                        .header("Authorization", "Bearer " + recruitToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.buckets").isArray());

        mockMvc.perform(get("/api/dashboard")
                        .header("Authorization", "Bearer " + recruitToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tasks.total").value(2))
                .andExpect(jsonPath("$.tasks.completed").value(1));

        // 8. Manager queries Progress Summary, Team Rollup, Open Risks, Feedback Themes & CSV exports
        mockMvc.perform(get("/api/reports/recruit-progress/{id}", recruit.getId())
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalTasks").value(2))
                .andExpect(jsonPath("$.completedTasks").value(1))
                .andExpect(jsonPath("$.loggedHours").value(1.5))
                .andExpect(jsonPath("$.checklists[0].totalTasks").value(2))
                .andExpect(jsonPath("$.checklists[0].completedTasks").value(1));

        mockMvc.perform(get("/api/reports/team-rollup")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows.length()").value(1))
                .andExpect(jsonPath("$.rows[0].openHighCriticalIssues").value(1));

        mockMvc.perform(get("/api/reports/open-risks")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows.length()").value(1));

        mockMvc.perform(get("/api/reports/feedback-themes")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows.length()").value(1))
                .andExpect(jsonPath("$.rows[0].positiveCount").value(1));

        for (String type : List.of("RECRUIT_PROGRESS", "TEAM_ROLLUP", "OPEN_RISKS", "FEEDBACK_THEMES")) {
            var req = get("/api/reports/export")
                    .param("type", type)
                    .param("format", "CSV")
                    .header("Authorization", "Bearer " + managerToken);
            if ("RECRUIT_PROGRESS".equals(type)) {
                req.param("recruit_id", recruit.getId().toString());
            }
            MvcResult csv = mockMvc.perform(req)
                    .andExpect(status().isOk())
                    .andExpect(content().contentTypeCompatibleWith("text/csv"))
                    .andReturn();
            assertThat(csv.getResponse().getContentAsString()).isNotBlank();
        }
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
