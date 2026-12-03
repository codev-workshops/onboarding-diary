package com.onboardingdiary.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import com.onboardingdiary.repository.DepartmentRepository;
import com.onboardingdiary.repository.IssueRepository;
import com.onboardingdiary.repository.TaskCategoryRepository;
import com.onboardingdiary.repository.TaskRepository;
import com.onboardingdiary.repository.UserRepository;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminAndRecruitIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private DepartmentRepository departmentRepository;

    @Autowired
    private TaskCategoryRepository taskCategoryRepository;

    @Autowired
    private TaskRepository taskRepository;

    @Autowired
    private IssueRepository issueRepository;

    private String adminToken;
    private UUID adminId;

    @BeforeEach
    void setUp() throws Exception {
        MvcResult loginRes = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "admin@onboardingdiary.local",
                                "password", "Admin123!"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode root = objectMapper.readTree(loginRes.getResponse().getContentAsString());
        adminToken = root.get("token").asText();
        adminId = UUID.fromString(root.get("user").get("id").asText());
    }

    private JsonNode signupUser(String name, String emailPrefix) throws Exception {
        String email = emailPrefix + "-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        MvcResult res = mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", name,
                                "email", email,
                                "password", "Welcome123"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString());
    }

    @Test
    void referenceEndpointsWorkForActiveUsersAndRejectPending() throws Exception {
        JsonNode pending = signupUser("Pending Ref", "pref");
        String pendingToken = pending.get("token").asText();

        mockMvc.perform(get("/api/departments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + pendingToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/departments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].code").value(org.hamcrest.Matchers.hasItem("ENGINEERING")));

        mockMvc.perform(get("/api/task-categories")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].code").value(org.hamcrest.Matchers.hasItem("TRAINING")));
    }

    @Test
    void firstManagerAutoClaimLeastReportsAutoAssignAndAtomicHandover() throws Exception {
        Department designDept = departmentRepository.findByCode("DESIGN").orElseThrow();
        Department productDept = departmentRepository.findByCode("PRODUCT").orElseThrow();
        TaskCategory cat = taskCategoryRepository.findByCode("TRAINING").orElseThrow();

        // 1. Create recruit in DESIGN when no manager exists yet -> managerId is null
        JsonNode r1Signup = signupUser("Recruit One", "r1");
        UUID r1Id = UUID.fromString(r1Signup.get("user").get("id").asText());

        mockMvc.perform(patch("/api/admin/users/" + r1Id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "role", "RECRUIT",
                                "departmentId", designDept.getId().toString(),
                                "version", 0
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("RECRUIT"))
                .andExpect(jsonPath("$.managerId").isEmpty());

        // Seed an open TODO task and a DRAFT task for r1 before any manager exists
        User r1Entity = userRepository.findWithRelationsById(r1Id).orElseThrow();
        Task todoTask = new Task();
        todoTask.setCreator(r1Entity);
        todoTask.setAssignee(r1Entity);
        todoTask.setEntryDate(LocalDate.of(2026, 12, 1));
        todoTask.setDepartment(designDept);
        todoTask.setTitle("Published Todo Task");
        todoTask.setDescription("Needs manager");
        todoTask.setCategory(cat);
        todoTask.setPriority(TaskPriority.MEDIUM);
        todoTask.setStatus(TaskStatus.TODO);
        todoTask = taskRepository.saveAndFlush(todoTask);

        Task draftTask = new Task();
        draftTask.setCreator(r1Entity);
        draftTask.setAssignee(r1Entity);
        draftTask.setEntryDate(LocalDate.of(2026, 12, 1));
        draftTask.setDepartment(designDept);
        draftTask.setTitle("Private Draft Task");
        draftTask.setDescription("Stays private");
        draftTask.setCategory(cat);
        draftTask.setPriority(TaskPriority.LOW);
        draftTask.setStatus(TaskStatus.DRAFT);
        draftTask = taskRepository.saveAndFlush(draftTask);

        // 2. Promote m1 to MANAGER in DESIGN -> auto-claims r1 and stamps TODO task, leaves DRAFT null
        JsonNode m1Signup = signupUser("Manager One", "m1");
        UUID m1Id = UUID.fromString(m1Signup.get("user").get("id").asText());
        String m1Token = m1Signup.get("token").asText();

        mockMvc.perform(patch("/api/admin/users/" + m1Id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "role", "MANAGER",
                                "departmentId", designDept.getId().toString(),
                                "version", 0
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("MANAGER"))
                .andExpect(jsonPath("$.activeReportCount").value(1));

        assertThat(userRepository.findWithRelationsById(r1Id).orElseThrow().getManager().getId()).isEqualTo(m1Id);
        assertThat(taskRepository.findById(todoTask.getId()).orElseThrow().getManager().getId()).isEqualTo(m1Id);
        assertThat(taskRepository.findById(draftTask.getId()).orElseThrow().getManager()).isNull();

        // 3. Promote m2 to MANAGER in DESIGN (0 reports) -> new recruit r2 with omitted managerId auto-assigned to m2
        JsonNode m2Signup = signupUser("Manager Two", "m2");
        UUID m2Id = UUID.fromString(m2Signup.get("user").get("id").asText());
        String m2Token = m2Signup.get("token").asText();

        mockMvc.perform(patch("/api/admin/users/" + m2Id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "role", "MANAGER",
                                "departmentId", designDept.getId().toString(),
                                "version", 0
                        ))))
                .andExpect(status().isOk());

        JsonNode r2Signup = signupUser("Recruit Two", "r2");
        UUID r2Id = UUID.fromString(r2Signup.get("user").get("id").asText());

        // Cross-department explicit manager fails with 400
        mockMvc.perform(patch("/api/admin/users/" + r2Id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "role", "RECRUIT",
                                "departmentId", productDept.getId().toString(),
                                "managerId", m1Id.toString(),
                                "version", 0
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_MANAGER_ASSIGNMENT"));

        // Least-reports auto-assign in DESIGN picks m2 (0 reports < m1's 1 report)
        mockMvc.perform(patch("/api/admin/users/" + r2Id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "role", "RECRUIT",
                                "departmentId", designDept.getId().toString(),
                                "version", 0
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.managerId").value(m2Id.toString()));

        // 4. Seed COMPLETED task & OPEN/RESOLVED issues for r1 stamped to m1, then test atomic handover on disable
        User m1Entity = userRepository.findWithRelationsById(m1Id).orElseThrow();
        r1Entity = userRepository.findWithRelationsById(r1Id).orElseThrow();

        Task completedTask = new Task();
        completedTask.setCreator(r1Entity);
        completedTask.setAssignee(r1Entity);
        completedTask.setEntryDate(LocalDate.of(2026, 12, 1));
        completedTask.setDepartment(designDept);
        completedTask.setManager(m1Entity);
        completedTask.setTitle("Historical Completed Task");
        completedTask.setDescription("Must keep m1");
        completedTask.setCategory(cat);
        completedTask.setPriority(TaskPriority.HIGH);
        completedTask.setStatus(TaskStatus.COMPLETED);
        completedTask = taskRepository.saveAndFlush(completedTask);

        Issue openIssue = new Issue();
        openIssue.setOwner(r1Entity);
        openIssue.setEntryDate(LocalDate.of(2026, 12, 1));
        openIssue.setDepartment(designDept);
        openIssue.setManager(m1Entity);
        openIssue.setTitle("Open Blocker");
        openIssue.setDescription("Moves to m2");
        openIssue.setSeverity(IssueSeverity.HIGH);
        openIssue.setStatus(IssueStatus.OPEN);
        openIssue = issueRepository.saveAndFlush(openIssue);

        Issue resolvedIssue = new Issue();
        resolvedIssue.setOwner(r1Entity);
        resolvedIssue.setEntryDate(LocalDate.of(2026, 12, 1));
        resolvedIssue.setDepartment(designDept);
        resolvedIssue.setManager(m1Entity);
        resolvedIssue.setTitle("Resolved Issue");
        resolvedIssue.setDescription("Stays with m1");
        resolvedIssue.setSeverity(IssueSeverity.LOW);
        resolvedIssue.setStatus(IssueStatus.RESOLVED);
        resolvedIssue.setResolutionNotes("Fixed");
        resolvedIssue = issueRepository.saveAndFlush(resolvedIssue);

        long m1Version = userRepository.findWithRelationsById(m1Id).orElseThrow().getVersion();

        // Disabling m1 without replacementManagerId -> 400 REPLACEMENT_MANAGER_REQUIRED
        mockMvc.perform(post("/api/admin/users/" + m1Id + "/disable")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("version", m1Version))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("REPLACEMENT_MANAGER_REQUIRED"));

        // Disabling m1 with valid replacement m2 -> atomic handover + immediate token revocation
        mockMvc.perform(post("/api/admin/users/" + m1Id + "/disable")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "version", m1Version,
                                "replacementManagerId", m2Id.toString()
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountStatus").value("DISABLED"));

        // m1's existing JWT is immediately rejected
        mockMvc.perform(get("/api/account/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + m1Token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("ACCOUNT_DISABLED"));

        // Verify handover: r1 + open records moved to m2; historical completed/resolved preserved m1
        assertThat(userRepository.findWithRelationsById(r1Id).orElseThrow().getManager().getId()).isEqualTo(m2Id);
        assertThat(taskRepository.findById(todoTask.getId()).orElseThrow().getManager().getId()).isEqualTo(m2Id);
        assertThat(issueRepository.findById(openIssue.getId()).orElseThrow().getManager().getId()).isEqualTo(m2Id);
        assertThat(taskRepository.findById(completedTask.getId()).orElseThrow().getManager().getId()).isEqualTo(m1Id);
        assertThat(issueRepository.findById(resolvedIssue.getId()).orElseThrow().getManager().getId()).isEqualTo(m1Id);

        // Verify GET /api/recruits for m2 returns both r1 and r2 and supports q search
        mockMvc.perform(get("/api/recruits")
                        .param("q", "Recruit One")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + m2Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(r1Id.toString()));
        mockMvc.perform(get("/api/recruits")
                        .param("q", "Recruit One")
                        .param("assignable", "true")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + m2Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));

        // Assignable lookup (US-58) excludes disabled recruits that the plain lookup still lists
        User disabledRecruit = userRepository.findWithRelationsById(r1Id).orElseThrow();
        disabledRecruit.setAccountStatus(AccountStatus.DISABLED);
        userRepository.saveAndFlush(disabledRecruit);
        mockMvc.perform(get("/api/recruits")
                        .param("q", "Recruit One")
                        .param("assignable", "true")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + m2Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        mockMvc.perform(get("/api/recruits")
                        .param("q", "Recruit One")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + m2Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void lastActiveAdminGuardAndPaginationSearchFilters() throws Exception {
        long adminVersion = userRepository.findWithRelationsById(adminId).orElseThrow().getVersion();

        // Cannot demote last active admin
        mockMvc.perform(patch("/api/admin/users/" + adminId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "role", "PENDING",
                                "version", adminVersion
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("LAST_ADMIN_GUARD"));

        // Cannot disable last active admin
        mockMvc.perform(post("/api/admin/users/" + adminId + "/disable")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("version", adminVersion))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("LAST_ADMIN_GUARD"));

        // Stale version on PATCH -> 409 OPTIMISTIC_LOCK_CONFLICT
        mockMvc.perform(patch("/api/admin/users/" + adminId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "role", "ADMIN",
                                "version", 999
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("OPTIMISTIC_LOCK_CONFLICT"));

        // Search & filter pagination
        mockMvc.perform(get("/api/admin/users")
                        .param("q", "admin@onboardingdiary")
                        .param("role", "ADMIN")
                        .param("status", "ACTIVE")
                        .param("page", "0")
                        .param("size", "20")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20));
    }
}
