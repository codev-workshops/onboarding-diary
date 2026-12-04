package com.onboardingdiary.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.onboardingdiary.domain.AccountStatus;
import com.onboardingdiary.domain.Department;
import com.onboardingdiary.domain.TaskCategory;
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
import com.onboardingdiary.security.JwtService;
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
class TaskIntegrationTest {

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
    private JwtService jwtService;

    private Department engineering;
    private TaskCategory envSetup;
    private User admin;
    private User managerA;
    private User managerB;
    private User recruit1;
    private User recruit2;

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

        engineering = departmentRepository.findByCode("ENGINEERING").orElseThrow();
        envSetup = taskCategoryRepository.findByCode("TRAINING").orElseThrow();
        admin = userRepository.findByEmailIgnoreCase("admin@onboardingdiary.local").orElseThrow();

        managerA = saveUser("mgr-a@tasks.test", "Manager A", UserRole.MANAGER, engineering, null);
        managerB = saveUser("mgr-b@tasks.test", "Manager B", UserRole.MANAGER, engineering, null);
        recruit1 = saveUser("rec1@tasks.test", "Recruit One", UserRole.RECRUIT, engineering, managerA);
        recruit2 = saveUser("rec2@tasks.test", "Recruit Two", UserRole.RECRUIT, engineering, managerB);
    }

    @Test
    void recruitLifecycleStateMachineStampingAndDeleteGuards() throws Exception {
        String recruitToken = jwtService.generateToken(recruit1);
        String managerAToken = jwtService.generateToken(managerA);
        String adminToken = jwtService.generateToken(admin);

        // Create DRAFT task
        MvcResult createRes = mockMvc.perform(post("/api/tasks")
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "entryDate", "2026-12-03",
                                "title", "Configure local JDK",
                                "description", "Install Java 17 and run Maven tests",
                                "categoryId", envSetup.getId(),
                                "priority", "HIGH"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.managerId").isEmpty())
                .andReturn();

        JsonNode created = objectMapper.readTree(createRes.getResponse().getContentAsString());
        UUID taskId = UUID.fromString(created.get("id").asText());
        long v0 = created.get("version").asLong();

        // Manager & Admin cannot view private DRAFT
        mockMvc.perform(get("/api/tasks/" + taskId)
                        .header("Authorization", "Bearer " + managerAToken))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/tasks/" + taskId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNotFound());

        // Invalid jump DRAFT -> COMPLETED rejected with 409
        mockMvc.perform(patch("/api/tasks/" + taskId)
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "status", "COMPLETED",
                                "version", v0
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("INVALID_STATE_TRANSITION"));

        // Publish DRAFT -> TODO stamps department & manager
        MvcResult pubRes = mockMvc.perform(patch("/api/tasks/" + taskId)
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "status", "TODO",
                                "version", v0
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("TODO"))
                .andExpect(jsonPath("$.managerId").value(managerA.getId().toString()))
                .andExpect(jsonPath("$.departmentId").value(engineering.getId().toString()))
                .andReturn();
        long v1 = objectMapper.readTree(pubRes.getResponse().getContentAsString()).get("version").asLong();

        // Manager A can now see it; Manager B cannot
        mockMvc.perform(get("/api/tasks/" + taskId)
                        .header("Authorization", "Bearer " + managerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Configure local JDK"));
        mockMvc.perform(get("/api/tasks/" + taskId)
                        .header("Authorization", "Bearer " + jwtService.generateToken(managerB)))
                .andExpect(status().isNotFound());

        // Manager cannot mutate tasks (403)
        mockMvc.perform(patch("/api/tasks/" + taskId)
                        .header("Authorization", "Bearer " + managerAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("title", "Hijack", "version", v1))))
                .andExpect(status().isForbidden());

        // Published task cannot be deleted (409)
        mockMvc.perform(delete("/api/tasks/" + taskId)
                        .header("Authorization", "Bearer " + recruitToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("DELETE_NOT_ALLOWED"));

        // Stale version rejected (409)
        mockMvc.perform(patch("/api/tasks/" + taskId)
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "IN_PROGRESS", "version", v0))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("OPTIMISTIC_LOCK_CONFLICT"));

        // TODO -> IN_PROGRESS -> COMPLETED
        MvcResult ipRes = mockMvc.perform(patch("/api/tasks/" + taskId)
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "IN_PROGRESS", "version", v1))))
                .andExpect(status().isOk())
                .andReturn();
        long v2 = objectMapper.readTree(ipRes.getResponse().getContentAsString()).get("version").asLong();

        MvcResult doneRes = mockMvc.perform(patch("/api/tasks/" + taskId)
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "COMPLETED", "version", v2))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andReturn();
        long v3 = objectMapper.readTree(doneRes.getResponse().getContentAsString()).get("version").asLong();

        // COMPLETED is terminal & immutable
        mockMvc.perform(patch("/api/tasks/" + taskId)
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("title", "Edited after complete", "version", v3))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("TERMINAL_STATE_IMMUTABLE"));
    }

    @Test
    void draftDeleteAndMultiValueFiltersPaginationAndCsvExportParity() throws Exception {
        String r1Token = jwtService.generateToken(recruit1);
        String r2Token = jwtService.generateToken(recruit2);
        String adminToken = jwtService.generateToken(admin);

        // Create & delete a draft
        MvcResult draftRes = mockMvc.perform(post("/api/tasks")
                        .header("Authorization", "Bearer " + r1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "entryDate", "2026-12-01",
                                "title", "Throwaway Draft",
                                "description", "Will be deleted",
                                "categoryId", envSetup.getId(),
                                "priority", "LOW"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        String draftId = objectMapper.readTree(draftRes.getResponse().getContentAsString()).get("id").asText();
        mockMvc.perform(delete("/api/tasks/" + draftId)
                        .header("Authorization", "Bearer " + r1Token))
                .andExpect(status().isNoContent());

        // Create 3 published tasks across 2 recruits (including formula-injection payload in description)
        for (int i = 1; i <= 2; i++) {
            mockMvc.perform(post("/api/tasks")
                            .header("Authorization", "Bearer " + r1Token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "entryDate", "2026-12-0" + i,
                                    "title", "R1 Task " + i,
                                    "description", i == 1 ? "=CMD() formula test" : "Regular description",
                                    "categoryId", envSetup.getId(),
                                    "priority", i == 1 ? "HIGH" : "LOW",
                                    "initialStatus", "TODO"
                            ))))
                    .andExpect(status().isCreated());
        }
        mockMvc.perform(post("/api/tasks")
                        .header("Authorization", "Bearer " + r2Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "entryDate", "2026-12-03",
                                "title", "R2 Task",
                                "description", "Second recruit task",
                                "categoryId", envSetup.getId(),
                                "priority", "MEDIUM",
                                "initialStatus", "TODO"
                        ))))
                .andExpect(status().isCreated());

        // Invalid date range returns 400
        mockMvc.perform(get("/api/tasks?from=2026-12-10&to=2026-12-01")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_DATE_RANGE"));

        // Admin paginated size=1 with multi-value priority filter
        mockMvc.perform(get("/api/tasks?priority=HIGH,MEDIUM&page=0&size=1")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content.length()").value(1));

        // Admin CSV export ignores pagination and includes Recruit column + formula neutralization
        MvcResult adminCsv = mockMvc.perform(get("/api/tasks/export.csv?priority=HIGH,MEDIUM")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"onboarding-tasks.csv\""))
                .andReturn();
        String adminCsvBody = adminCsv.getResponse().getContentAsString();
        assertThat(adminCsvBody).startsWith("Date,Assignee,Created By,Title,Category,Priority,Status,Due Date,Estimate (h),Time Spent (h),Tags,Checklist,Description");
        assertThat(adminCsvBody).contains("R1 Task 1");
        assertThat(adminCsvBody).contains("R2 Task");
        assertThat(adminCsvBody).contains("'=CMD() formula test");

        // Recruit CSV export omits Recruit column and only includes own rows
        MvcResult recruitCsv = mockMvc.perform(get("/api/tasks/export.csv")
                        .header("Authorization", "Bearer " + r1Token))
                .andExpect(status().isOk())
                .andReturn();
        String recruitCsvBody = recruitCsv.getResponse().getContentAsString();
        assertThat(recruitCsvBody).startsWith("Date,Created By,Title,Category,Priority,Status,Due Date,Estimate (h),Time Spent (h),Tags,Checklist,Description");
        assertThat(recruitCsvBody).doesNotContain("R2 Task");
    }

    private User saveUser(String email, String name, UserRole role, Department dept, User manager) {
        User user = new User();
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode("Password123!"));
        user.setName(name);
        user.setRole(role);
        user.setAccountStatus(AccountStatus.ACTIVE);
        user.setDepartment(dept);
        user.setManager(manager);
        return userRepository.saveAndFlush(user);
    }
}
