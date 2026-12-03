package com.onboardingdiary.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.onboardingdiary.domain.AccountStatus;
import com.onboardingdiary.domain.Department;
import com.onboardingdiary.domain.Task;
import com.onboardingdiary.domain.TaskCategory;
import com.onboardingdiary.domain.User;
import com.onboardingdiary.domain.UserRole;
import com.onboardingdiary.repository.AuditEventRepository;
import com.onboardingdiary.repository.DepartmentRepository;
import com.onboardingdiary.repository.TaskCategoryRepository;
import com.onboardingdiary.repository.TaskRepository;
import com.onboardingdiary.repository.UserRepository;
import com.onboardingdiary.security.JwtService;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ReferenceDataAdminIntegrationTest {

    private static final String PREFIX = "T13_";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private AuditEventRepository auditEventRepository;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private TaskCategoryRepository taskCategoryRepository;
    @Autowired private TaskRepository taskRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtService jwtService;

    private String adminToken;

    @BeforeEach
    void setUp() {
        adminToken = jwtService.generateToken(userRepository.findByEmailIgnoreCase("admin@onboardingdiary.local").orElseThrow());
    }

    /** Shared in-memory DB: remove everything this class created so other suites see only seed data. */
    @AfterEach
    void cleanUp() {
        auditEventRepository.deleteAll();
        taskRepository.findAll().stream()
                .filter(t -> t.getTitle().startsWith(PREFIX))
                .forEach(taskRepository::delete);
        userRepository.findAll().stream()
                .filter(u -> u.getEmail().endsWith("@refdata.test"))
                .forEach(userRepository::delete);
        taskCategoryRepository.findAll().stream()
                .filter(c -> c.getCode().startsWith(PREFIX))
                .forEach(taskCategoryRepository::delete);
        departmentRepository.findAll().stream()
                .filter(d -> d.getCode().startsWith(PREFIX))
                .forEach(departmentRepository::delete);
    }

    @Test
    void databaseRejectsCaseVariantNamesWithinScope() {
        TaskCategory global = new TaskCategory();
        global.setCode(PREFIX + "DUP_CAT");
        global.setName(taskCategoryRepository.findByCode("TRAINING").orElseThrow().getName().toUpperCase());
        assertThatThrownBy(() -> taskCategoryRepository.saveAndFlush(global))
                .isInstanceOf(DataIntegrityViolationException.class);

        Department department = new Department();
        department.setCode(PREFIX + "DUP_DEPT");
        department.setName("operations");
        assertThatThrownBy(() -> departmentRepository.saveAndFlush(department))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void departmentCrudValidationAndDeleteGuards() throws Exception {
        JsonNode created = json(send(post("/api/admin/departments"), adminToken,
                Map.of("code", PREFIX + "OPS", "name", "Ops Team")).andExpect(status().isCreated()));
        String id = created.get("id").asText();
        assertThat(created.get("active").asBoolean()).isTrue();
        assertThat(created.get("inUse").asBoolean()).isFalse();

        send(post("/api/admin/departments"), adminToken, Map.of("code", PREFIX + "OPS", "name", "Other"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("DUPLICATE_CODE"));
        send(post("/api/admin/departments"), adminToken, Map.of("code", PREFIX + "OPS2", "name", "ops team"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("DUPLICATE_NAME"));
        send(post("/api/admin/departments"), adminToken, Map.of("code", "bad-code", "name", "Bad"))
                .andExpect(status().isBadRequest());

        send(patch("/api/admin/departments/" + id), adminToken, Map.of("name", "Ops Unit", "version", 5))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("OPTIMISTIC_LOCK_CONFLICT"));
        send(patch("/api/admin/departments/" + id), adminToken,
                Map.of("name", "Ops Unit", "version", created.get("version").asLong(), "code", "IGNORED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Ops Unit"))
                .andExpect(jsonPath("$.code").value(PREFIX + "OPS"));

        send(get("/api/admin/departments?q=t13_o&active=true"), adminToken, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].userCount").value(0));

        // Deactivated: hidden from the default list, present (inactive) for filters.
        send(post("/api/admin/departments/" + id + "/deactivate"), adminToken, null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
        send(get("/api/departments"), adminToken, null)
                .andExpect(jsonPath("$[*].code").value(not(hasItem(PREFIX + "OPS"))));
        send(get("/api/departments?include_inactive=true"), adminToken, null)
                .andExpect(jsonPath("$[?(@.code == '" + PREFIX + "OPS')].active").value(false));
        send(post("/api/admin/departments/" + id + "/reactivate"), adminToken, null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(true));
        send(get("/api/departments"), adminToken, null)
                .andExpect(jsonPath("$[*].code").value(hasItem(PREFIX + "OPS")));

        // A user or a category in the department blocks deletion.
        Department department = departmentRepository.findById(UUID.fromString(id)).orElseThrow();
        User user = saveUser("ops@refdata.test", UserRole.MANAGER, department);
        send(get("/api/admin/departments?q=" + PREFIX + "OPS"), adminToken, null)
                .andExpect(jsonPath("$.content[0].userCount").value(1))
                .andExpect(jsonPath("$.content[0].inUse").value(true));
        send(delete("/api/admin/departments/" + id), adminToken, null)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("REFERENCE_DATA_IN_USE"));
        userRepository.delete(user);

        String categoryId = json(send(post("/api/admin/task-categories"), adminToken,
                Map.of("code", PREFIX + "OPS_CAT", "name", "Ops onboarding", "departmentId", id))
                .andExpect(status().isCreated())).get("id").asText();
        send(delete("/api/admin/departments/" + id), adminToken, null)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("REFERENCE_DATA_IN_USE"));
        send(delete("/api/admin/task-categories/" + categoryId), adminToken, null).andExpect(status().isNoContent());

        send(delete("/api/admin/departments/" + id), adminToken, null).andExpect(status().isNoContent());
        assertThat(departmentRepository.findById(UUID.fromString(id))).isEmpty();
    }

    @Test
    void referenceAdminEndpointsAreAdminOnly() throws Exception {
        Department engineering = departmentRepository.findByCode("ENGINEERING").orElseThrow();
        String managerToken = jwtService.generateToken(saveUser("mgr@refdata.test", UserRole.MANAGER, engineering));
        send(get("/api/admin/departments"), managerToken, null).andExpect(status().isForbidden());
        send(post("/api/admin/task-categories"), managerToken, Map.of("code", PREFIX + "X", "name", "X"))
                .andExpect(status().isForbidden());
    }

    @Test
    void categoryScopeUniquenessAndInUseRules() throws Exception {
        Department engineering = departmentRepository.findByCode("ENGINEERING").orElseThrow();
        Department design = departmentRepository.findByCode("DESIGN").orElseThrow();

        JsonNode global = json(send(post("/api/admin/task-categories"), adminToken,
                Map.of("code", PREFIX + "GLOBAL", "name", "Shared Topic")).andExpect(status().isCreated()));
        assertThat(global.get("departmentId").isNull()).isTrue();
        send(post("/api/admin/task-categories"), adminToken, Map.of("code", PREFIX + "GLOBAL2", "name", "shared topic"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("DUPLICATE_NAME"));
        // Same name is fine in a different scope.
        JsonNode scoped = json(send(post("/api/admin/task-categories"), adminToken,
                Map.of("code", PREFIX + "ENG", "name", "Shared Topic", "departmentId", engineering.getId().toString()))
                .andExpect(status().isCreated()));
        send(post("/api/admin/task-categories"), adminToken,
                Map.of("code", PREFIX + "ENG2", "name", "SHARED TOPIC", "departmentId", engineering.getId().toString()))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("DUPLICATE_NAME"));

        send(get("/api/admin/task-categories?global=true&q=" + PREFIX), adminToken, null)
                .andExpect(jsonPath("$.totalElements").value(1));
        send(get("/api/admin/task-categories?department_id=" + engineering.getId() + "&q=" + PREFIX), adminToken, null)
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].departmentName").value(engineering.getName()));

        // Rescope while unused.
        Map<String, Object> rescope = new HashMap<>();
        rescope.put("name", "Shared Topic");
        rescope.put("departmentId", design.getId().toString());
        rescope.put("version", scoped.get("version").asLong());
        JsonNode moved = json(send(patch("/api/admin/task-categories/" + scoped.get("id").asText()), adminToken, rescope)
                .andExpect(status().isOk()));
        assertThat(moved.get("departmentId").asText()).isEqualTo(design.getId().toString());

        // Once a task uses it, scope is locked and delete is refused.
        User recruit = saveUser("rec@refdata.test", UserRole.RECRUIT, design);
        TaskCategory category = taskCategoryRepository.findById(UUID.fromString(moved.get("id").asText())).orElseThrow();
        saveTask(recruit, category);
        rescope.put("departmentId", null);
        rescope.put("version", moved.get("version").asLong());
        send(patch("/api/admin/task-categories/" + category.getId()), adminToken, rescope)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("CATEGORY_SCOPE_LOCKED"));
        rescope.put("departmentId", design.getId().toString());
        rescope.put("name", "Design Topic");
        send(patch("/api/admin/task-categories/" + category.getId()), adminToken, rescope)
                .andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Design Topic"));
        send(delete("/api/admin/task-categories/" + category.getId()), adminToken, null)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("REFERENCE_DATA_IN_USE"));
        send(get("/api/admin/task-categories?q=" + PREFIX + "ENG"), adminToken, null)
                .andExpect(jsonPath("$.content[0].taskCount").value(1));

        send(delete("/api/admin/task-categories/" + global.get("id").asText()), adminToken, null)
                .andExpect(status().isNoContent());
    }

    @Test
    void selectableCategoriesAndTaskValidation() throws Exception {
        Department dept = departmentRepository.saveAndFlush(department(PREFIX + "SEL", "Selectable Dept"));
        Department other = departmentRepository.saveAndFlush(department(PREFIX + "SEL_OTHER", "Other Dept"));
        TaskCategory global = taskCategoryRepository.saveAndFlush(category(PREFIX + "G_ACTIVE", "Global Active", null, true));
        TaskCategory globalInactive = taskCategoryRepository.saveAndFlush(category(PREFIX + "G_OFF", "Global Off", null, false));
        TaskCategory own = taskCategoryRepository.saveAndFlush(category(PREFIX + "OWN", "Own Dept", dept, true));
        TaskCategory ownInactive = taskCategoryRepository.saveAndFlush(category(PREFIX + "OWN_OFF", "Own Off", dept, false));
        TaskCategory foreign = taskCategoryRepository.saveAndFlush(category(PREFIX + "FOREIGN", "Foreign", other, true));

        User recruit = saveUser("sel@refdata.test", UserRole.RECRUIT, dept);
        String token = jwtService.generateToken(recruit);

        send(get("/api/task-categories"), token, null)
                .andExpect(jsonPath("$[*].code").value(hasItem(global.getCode())))
                .andExpect(jsonPath("$[*].code").value(hasItem(own.getCode())))
                .andExpect(jsonPath("$[*].code").value(not(hasItem(globalInactive.getCode()))))
                .andExpect(jsonPath("$[*].code").value(not(hasItem(ownInactive.getCode()))))
                .andExpect(jsonPath("$[*].code").value(not(hasItem(foreign.getCode()))));
        send(get("/api/task-categories?include_inactive=true"), token, null)
                .andExpect(jsonPath("$[?(@.code == '" + ownInactive.getCode() + "')].active").value(false))
                .andExpect(jsonPath("$[*].code").value(hasItem(foreign.getCode())));

        createTask(token, globalInactive).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("CATEGORY_INACTIVE"));
        createTask(token, foreign).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("CATEGORY_NOT_AVAILABLE"));
        JsonNode task = json(createTask(token, own).andExpect(status().isCreated()));

        // Department deactivated: its categories disappear for the recruit, through the cache.
        send(post("/api/admin/departments/" + dept.getId() + "/deactivate"), adminToken, null).andExpect(status().isOk());
        send(get("/api/task-categories"), token, null)
                .andExpect(jsonPath("$[*].code").value(not(hasItem(own.getCode()))))
                .andExpect(jsonPath("$[*].code").value(hasItem(global.getCode())));
        createTask(token, own).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("CATEGORY_NOT_AVAILABLE"));

        // Category deactivated: the task keeps it and may still be saved without changing it.
        send(post("/api/admin/task-categories/" + own.getId() + "/deactivate"), adminToken, null).andExpect(status().isOk());
        String taskId = task.get("id").asText();
        JsonNode saved = json(send(patch("/api/tasks/" + taskId), token, Map.of(
                "title", PREFIX + "renamed", "categoryId", own.getId().toString(), "version", task.get("version").asLong()))
                .andExpect(status().isOk()));
        assertThat(saved.get("categoryId").asText()).isEqualTo(own.getId().toString());
        send(patch("/api/tasks/" + taskId), token, Map.of(
                "categoryId", globalInactive.getId().toString(), "version", saved.get("version").asLong()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("CATEGORY_INACTIVE"));
        send(patch("/api/tasks/" + taskId), token, Map.of(
                "categoryId", global.getId().toString(), "version", saved.get("version").asLong()))
                .andExpect(status().isOk());
    }

    @Test
    void inactiveDepartmentCannotBeNewlyAssignedButExistingUsersKeepIt() throws Exception {
        Department dept = departmentRepository.saveAndFlush(department(PREFIX + "INACT", "Inactive Dept"));
        User manager = saveUser("keep@refdata.test", UserRole.MANAGER, dept);
        User pending = saveUser("new@refdata.test", UserRole.PENDING, null);
        send(post("/api/admin/departments/" + dept.getId() + "/deactivate"), adminToken, null).andExpect(status().isOk());

        send(patch("/api/admin/users/" + pending.getId()), adminToken, Map.of(
                "role", "RECRUIT", "departmentId", dept.getId().toString(), "version", pending.getVersion()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("DEPARTMENT_INACTIVE"));
        send(patch("/api/admin/users/" + manager.getId()), adminToken, Map.of(
                "role", "MANAGER", "departmentId", dept.getId().toString(), "version", manager.getVersion()))
                .andExpect(status().isOk());
    }

    private ResultActions createTask(String token, TaskCategory category) throws Exception {
        return send(post("/api/tasks"), token, Map.of(
                "entryDate", "2026-12-03", "title", PREFIX + "task", "description", "Reference data check",
                "categoryId", category.getId().toString(), "priority", "LOW"));
    }

    private ResultActions send(MockHttpServletRequestBuilder builder, String token, Object body) throws Exception {
        builder.header("Authorization", "Bearer " + token);
        if (body != null) {
            builder.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body));
        }
        return mockMvc.perform(builder);
    }

    private JsonNode json(ResultActions actions) throws Exception {
        return objectMapper.readTree(actions.andReturn().getResponse().getContentAsString());
    }

    private static Department department(String code, String name) {
        Department d = new Department();
        d.setCode(code);
        d.setName(name);
        return d;
    }

    private static TaskCategory category(String code, String name, Department department, boolean active) {
        TaskCategory c = new TaskCategory();
        c.setCode(code);
        c.setName(name);
        c.setDepartment(department);
        c.setActive(active);
        return c;
    }

    private void saveTask(User recruit, TaskCategory category) {
        Task task = new Task();
        task.setCreator(recruit);
        task.setAssignee(recruit);
        task.setEntryDate(java.time.LocalDate.of(2026, 12, 1));
        task.setTitle(PREFIX + "seeded");
        task.setDescription("Seeded");
        task.setCategory(category);
        task.setPriority(com.onboardingdiary.domain.TaskPriority.LOW);
        task.setStatus(com.onboardingdiary.domain.TaskStatus.DRAFT);
        taskRepository.saveAndFlush(task);
    }

    private User saveUser(String email, UserRole role, Department dept) {
        User user = new User();
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode("Password123!"));
        user.setName(email);
        user.setRole(role);
        user.setAccountStatus(AccountStatus.ACTIVE);
        user.setDepartment(dept);
        return userRepository.saveAndFlush(user);
    }
}
