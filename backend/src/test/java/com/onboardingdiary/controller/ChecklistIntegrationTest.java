package com.onboardingdiary.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
import com.onboardingdiary.repository.ChecklistItemRepository;
import com.onboardingdiary.repository.ChecklistRepository;
import com.onboardingdiary.repository.ChecklistRunRepository;
import com.onboardingdiary.repository.DepartmentRepository;
import com.onboardingdiary.repository.TaskCategoryRepository;
import com.onboardingdiary.repository.TaskRepository;
import com.onboardingdiary.repository.TimeEntryRepository;
import com.onboardingdiary.repository.UserRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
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
class ChecklistIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private TaskCategoryRepository taskCategoryRepository;
    @Autowired private ChecklistRepository checklistRepository;
    @Autowired private ChecklistItemRepository checklistItemRepository;
    @Autowired private ChecklistRunRepository checklistRunRepository;
    @Autowired private TaskRepository taskRepository;
    @Autowired private TimeEntryRepository timeEntryRepository;
    @Autowired private AuditEventRepository auditEventRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    private Department engDept;
    private Department prodDept;
    private TaskCategory globalCat;
    private TaskCategory engCat;
    private User admin;
    private User managerEng;
    private User managerEng2;
    private User managerProd;
    private User recruitEng;
    private String adminToken;
    private String managerEngToken;
    private String managerProdToken;
    private String recruitEngToken;

    private final List<UUID> createdUserIds = new ArrayList<>();
    private final List<UUID> createdCategoryIds = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        List<Department> activeDepts = departmentRepository.findByActiveTrueOrderByNameAsc();
        engDept = activeDepts.get(0);
        prodDept = activeDepts.get(1);
        globalCat = taskCategoryRepository.findActiveGlobal().get(0);

        String suffix = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        engCat = new TaskCategory();
        engCat.setCode("ENGCL_" + suffix);
        engCat.setName("Eng Spec " + suffix);
        engCat.setDepartment(engDept);
        engCat.setActive(true);
        engCat.refreshNameKey();
        engCat = taskCategoryRepository.saveAndFlush(engCat);
        createdCategoryIds.add(engCat.getId());

        String tag = UUID.randomUUID().toString().substring(0, 8);
        admin = createUser("cl-admin-" + tag + "@test.local", "Admin CL", UserRole.ADMIN, null, null);
        managerEng = createUser("cl-mgreng-" + tag + "@test.local", "Manager Eng", UserRole.MANAGER, engDept, null);
        managerEng2 = createUser("cl-mgreng2-" + tag + "@test.local", "Manager Eng 2", UserRole.MANAGER, engDept, null);
        managerProd = createUser("cl-mgrprod-" + tag + "@test.local", "Manager Prod", UserRole.MANAGER, prodDept, null);
        recruitEng = createUser("cl-receng-" + tag + "@test.local", "Recruit Eng", UserRole.RECRUIT, engDept, managerEng);

        adminToken = login(admin.getEmail());
        managerEngToken = login(managerEng.getEmail());
        managerProdToken = login(managerProd.getEmail());
        recruitEngToken = login(recruitEng.getEmail());
    }

    @AfterEach
    void tearDown() {
        timeEntryRepository.deleteAll();
        auditEventRepository.deleteAll();
        taskRepository.deleteAll();
        checklistRunRepository.deleteAll();
        checklistRepository.deleteAll();
        for (UUID uid : createdUserIds) {
            userRepository.findById(uid).ifPresent(u -> {
                u.setManager(null);
                userRepository.saveAndFlush(u);
            });
        }
        for (UUID uid : createdUserIds) {
            userRepository.findById(uid).ifPresent(userRepository::delete);
        }
        userRepository.flush();
        for (UUID cid : createdCategoryIds) {
            taskCategoryRepository.findById(cid).ifPresent(taskCategoryRepository::delete);
        }
        taskCategoryRepository.flush();
        createdUserIds.clear();
        createdCategoryIds.clear();
    }

    @Test
    void crudPermissionsValidationAndCategoryGuard() throws Exception {
        // Recruit blocked with 403 CHECKLIST_OUT_OF_SCOPE
        mockMvc.perform(get("/api/checklists").header("Authorization", "Bearer " + recruitEngToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("CHECKLIST_OUT_OF_SCOPE"));

        // Manager cannot create or filter another department
        mockMvc.perform(post("/api/checklists")
                        .header("Authorization", "Bearer " + managerEngToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "departmentId", prodDept.getId(),
                                "name", "Cross Dept",
                                "creationMode", "AUTO"
                        ))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("CHECKLIST_OUT_OF_SCOPE"));

        mockMvc.perform(get("/api/checklists").param("department_id", prodDept.getId().toString())
                        .header("Authorization", "Bearer " + managerEngToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("CHECKLIST_OUT_OF_SCOPE"));

        // Manager creates disabled empty checklist in own dept
        MvcResult createRes = mockMvc.perform(post("/api/checklists")
                        .header("Authorization", "Bearer " + managerEngToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "departmentId", engDept.getId(),
                                "name", "Engineering Basics",
                                "description", "Week 1 setup",
                                "creationMode", "AUTO",
                                "items", List.of()
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.enabled").value(false))
                .andReturn();
        JsonNode created = objectMapper.readTree(createRes.getResponse().getContentAsString());
        String clId = created.get("id").asText();
        long version = created.get("version").asLong();

        // Manager of another department gets 404 on single-record read (hides existence)
        mockMvc.perform(get("/api/checklists/" + clId).header("Authorization", "Bearer " + managerProdToken))
                .andExpect(status().isNotFound());

        // Case-insensitive duplicate name in same dept -> 409 CHECKLIST_NAME_TAKEN
        mockMvc.perform(post("/api/checklists")
                        .header("Authorization", "Bearer " + managerEngToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "departmentId", engDept.getId(),
                                "name", "engineering basics",
                                "creationMode", "MANUAL"
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("CHECKLIST_NAME_TAKEN"));

        // Enabling empty checklist -> 400 CHECKLIST_EMPTY
        mockMvc.perform(patch("/api/checklists/" + clId + "/enabled")
                        .header("Authorization", "Bearer " + managerEngToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("enabled", true, "version", version))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("CHECKLIST_EMPTY"));

        // Update with a valid row using engCat and enable it
        MvcResult updRes = mockMvc.perform(put("/api/checklists/" + clId)
                        .header("Authorization", "Bearer " + managerEngToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "departmentId", engDept.getId(),
                                "name", "Engineering Basics",
                                "creationMode", "AUTO",
                                "enabled", true,
                                "version", version,
                                "items", List.of(Map.of(
                                        "sortOrder", 0,
                                        "title", "Set up IDE",
                                        "description", "Install IntelliJ",
                                        "categoryId", engCat.getId(),
                                        "priority", "HIGH",
                                        "dueInDays", 3,
                                        "estimateHours", new BigDecimal("2.50")
                                ))
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true))
                .andReturn();
        version = objectMapper.readTree(updRes.getResponse().getContentAsString()).get("version").asLong();

        // Admin cannot deactivate engCat while enabled checklist uses it -> 409 REFERENCE_DATA_IN_USE
        mockMvc.perform(post("/api/admin/task-categories/" + engCat.getId() + "/deactivate")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("REFERENCE_DATA_IN_USE"));

        // Disable checklist, then delete succeeds while no runs exist
        mockMvc.perform(patch("/api/checklists/" + clId + "/enabled")
                        .header("Authorization", "Bearer " + managerEngToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("enabled", false, "version", version))))
                .andExpect(status().isOk());

        mockMvc.perform(delete("/api/checklists/" + clId)
                        .header("Authorization", "Bearer " + managerEngToken))
                .andExpect(status().isNoContent());
    }

    @Test
    void duplicateMapsAndOptionallyCreatesMissingCategories() throws Exception {
        // Create checklist in ENG with 1 Global category row + 1 ENG-specific category row
        MvcResult createRes = mockMvc.perform(post("/api/checklists")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "departmentId", engDept.getId(),
                                "name", "Core Onboarding",
                                "creationMode", "MANUAL",
                                "enabled", true,
                                "items", List.of(
                                        Map.of("sortOrder", 0, "title", "Global task", "categoryId", globalCat.getId(), "priority", "MEDIUM"),
                                        Map.of("sortOrder", 1, "title", "Dept task", "categoryId", engCat.getId(), "priority", "HIGH")
                                )
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        String clId = objectMapper.readTree(createRes.getResponse().getContentAsString()).get("id").asText();

        // Manager cannot duplicate
        mockMvc.perform(post("/api/checklists/" + clId + "/duplicate")
                        .header("Authorization", "Bearer " + managerEngToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "departmentId", prodDept.getId(),
                                "createMissingCategories", false
                        ))))
                .andExpect(status().isForbidden());

        // Duplicate to PROD without creating missing categories -> disabled, global kept, dept category cleared
        mockMvc.perform(post("/api/checklists/" + clId + "/duplicate")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "departmentId", prodDept.getId(),
                                "name", "Prod Copy Clear",
                                "createMissingCategories", false
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.items[0].categoryId").value(globalCat.getId().toString()))
                .andExpect(jsonPath("$.items[1].categoryId").doesNotExist());

        // Duplicate to PROD WITH createMissingCategories=true -> creates <code_PROD> in target dept
        MvcResult dupCreate = mockMvc.perform(post("/api/checklists/" + clId + "/duplicate")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "departmentId", prodDept.getId(),
                                "name", "Prod Copy Create",
                                "createMissingCategories", true
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.items[1].categoryId").isNotEmpty())
                .andReturn();
        UUID newCatId = UUID.fromString(
                objectMapper.readTree(dupCreate.getResponse().getContentAsString()).get("items").get(1).get("categoryId").asText()
        );
        createdCategoryIds.add(newCatId);
        TaskCategory createdCat = taskCategoryRepository.findById(newCatId).orElseThrow();
        assertThat(createdCat.getDepartment().getId()).isEqualTo(prodDept.getId());
        assertThat(createdCat.getName()).isEqualTo(engCat.getName());
    }

    @Test
    void autoGenerationOnFirstAssignmentManualRunConcurrencyProgressAndCsv() throws Exception {
        // Create 1 enabled AUTO checklist + 1 enabled MANUAL checklist in ENG
        MvcResult autoRes = mockMvc.perform(post("/api/checklists")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "departmentId", engDept.getId(),
                                "name", "Auto Day One",
                                "creationMode", "AUTO",
                                "enabled", true,
                                "items", List.of(
                                        Map.of("sortOrder", 0, "title", "Sign handbook", "categoryId", globalCat.getId(),
                                                "priority", "HIGH", "dueInDays", 2, "estimateHours", new BigDecimal("2.00")),
                                        Map.of("sortOrder", 1, "title", "Clone repo", "categoryId", engCat.getId(),
                                                "priority", "MEDIUM", "dueInDays", 5, "estimateHours", new BigDecimal("4.00"))
                                )
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        String autoClId = objectMapper.readTree(autoRes.getResponse().getContentAsString()).get("id").asText();

        MvcResult manualRes = mockMvc.perform(post("/api/checklists")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "departmentId", engDept.getId(),
                                "name", "Manual Security",
                                "creationMode", "MANUAL",
                                "enabled", true,
                                "items", List.of(
                                        Map.of("sortOrder", 0, "title", "Complete security quiz", "categoryId", globalCat.getId(),
                                                "priority", "HIGH", "dueInDays", 1, "estimateHours", new BigDecimal("1.50"))
                                )
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        String manualClId = objectMapper.readTree(manualRes.getResponse().getContentAsString()).get("id").asText();

        // Create a PENDING user and activate them as RECRUIT in ENG with managerEng -> triggers AUTO checklist
        String pendingTag = UUID.randomUUID().toString().substring(0, 8);
        User pending = createUser("cl-pend-" + pendingTag + "@test.local", "New Recruit", UserRole.PENDING, null, null);

        mockMvc.perform(patch("/api/admin/users/" + pending.getId())
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "role", "RECRUIT",
                                "departmentId", engDept.getId(),
                                "managerId", managerEng.getId(),
                                "version", pending.getVersion()
                        ))))
                .andExpect(status().isOk());

        String newRecruitToken = login(pending.getEmail());

        // Verify 2 tasks generated by AUTO checklist (and MANUAL did not auto-run)
        MvcResult taskListRes = mockMvc.perform(get("/api/tasks")
                        .param("checklist_id", autoClId)
                        .header("Authorization", "Bearer " + newRecruitToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].checklist.name").value("Auto Day One"))
                .andExpect(jsonPath("$.content[0].creatorId").value(managerEng.getId().toString()))
                .andReturn();
        JsonNode tasks = objectMapper.readTree(taskListRes.getResponse().getContentAsString()).get("content");
        String firstTaskId = tasks.get(0).get("id").asText();
        long firstTaskVersion = tasks.get(0).get("version").asLong();

        // Recruit cannot delete checklist task -> 403
        mockMvc.perform(delete("/api/tasks/" + firstTaskId)
                        .header("Authorization", "Bearer " + newRecruitToken))
                .andExpect(status().isForbidden());

        // Manager-only change does NOT re-run AUTO checklist
        User refreshed = userRepository.findById(pending.getId()).orElseThrow();
        mockMvc.perform(patch("/api/admin/users/" + pending.getId())
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "role", "RECRUIT",
                                "departmentId", engDept.getId(),
                                "managerId", managerEng2.getId(),
                                "version", refreshed.getVersion()
                        ))))
                .andExpect(status().isOk());
        assertThat(checklistRunRepository.countByChecklistId(UUID.fromString(autoClId))).isEqualTo(1L);

        // Checklist with runs cannot be deleted -> 409 CHECKLIST_HAS_RUNS
        mockMvc.perform(delete("/api/checklists/" + autoClId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("CHECKLIST_HAS_RUNS"));

        // Log 90 minutes (1.50 h) while IN_PROGRESS, then mark COMPLETED -> verify progress metrics
        long currentTaskVersion = taskRepository.findById(UUID.fromString(firstTaskId)).orElseThrow().getVersion();
        mockMvc.perform(patch("/api/tasks/" + firstTaskId)
                        .header("Authorization", "Bearer " + newRecruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "IN_PROGRESS", "version", currentTaskVersion))))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/tasks/" + firstTaskId + "/time-entries")
                        .header("Authorization", "Bearer " + newRecruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "entryDate", LocalDate.now().toString(),
                                "minutes", 90,
                                "note", "Completed setup"
                        ))))
                .andExpect(status().isCreated());
        mockMvc.perform(patch("/api/tasks/" + firstTaskId)
                        .header("Authorization", "Bearer " + newRecruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "COMPLETED", "version", currentTaskVersion + 1))))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/recruits/" + pending.getId() + "/checklist-progress")
                        .header("Authorization", "Bearer " + newRecruitToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].totalTasks").value(2))
                .andExpect(jsonPath("$[0].completedTasks").value(1))
                .andExpect(jsonPath("$[0].totalEstimateHours").value(6.0))
                .andExpect(jsonPath("$[0].loggedHours").value(1.5));

        // Task CSV includes Checklist column
        MvcResult csvRes = mockMvc.perform(get("/api/tasks/export.csv")
                        .param("checklist_id", autoClId)
                        .header("Authorization", "Bearer " + newRecruitToken))
                .andExpect(status().isOk())
                .andReturn();
        String csvBody = csvRes.getResponse().getContentAsString();
        assertThat(csvBody).contains(",Checklist,Description");
        assertThat(csvBody).contains("Auto Day One");

        // Concurrent MANUAL runs for recruitEng -> exactly one 201 and one 409 CHECKLIST_ALREADY_RUN
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Callable<Integer> call = () -> mockMvc.perform(post("/api/checklists/" + manualClId + "/runs")
                            .header("Authorization", "Bearer " + managerEngToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("recruitId", recruitEng.getId()))))
                    .andReturn()
                    .getResponse()
                    .getStatus();
            List<Future<Integer>> futures = pool.invokeAll(List.of(call, call));
            List<Integer> statuses = List.of(futures.get(0).get(), futures.get(1).get());
            assertThat(statuses).containsExactlyInAnyOrder(201, 409);
        } finally {
            pool.shutdownNow();
        }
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
        u = userRepository.saveAndFlush(u);
        createdUserIds.add(u.getId());
        return u;
    }

    private String login(String email) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", "Password123!"))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("token").asText();
    }
}
