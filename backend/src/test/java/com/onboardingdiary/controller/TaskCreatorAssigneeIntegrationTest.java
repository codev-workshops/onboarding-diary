package com.onboardingdiary.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.onboardingdiary.domain.AccountStatus;
import com.onboardingdiary.domain.Department;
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
import com.onboardingdiary.security.JwtService;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/** US-57: tasks have a creator and an assignee; Recruit scoping follows the assignee. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TaskCreatorAssigneeIntegrationTest {

    private static final Pattern OWNER = Pattern.compile("owner", Pattern.CASE_INSENSITIVE);

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private AuditEventRepository auditEventRepository;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private TaskCategoryRepository taskCategoryRepository;
    @Autowired private TaskRepository taskRepository;
    @Autowired private IssueRepository issueRepository;
    @Autowired private FeedbackRepository feedbackRepository;
    @Autowired private AdditionalNoteRepository noteRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtService jwtService;
    @Autowired private JdbcTemplate jdbcTemplate;

    private TaskCategory category;
    private User manager;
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

        Department engineering = departmentRepository.findByCode("ENGINEERING").orElseThrow();
        category = taskCategoryRepository.findByCode("TRAINING").orElseThrow();
        manager = saveUser("mgr@assignee.test", "Morgan Manager", UserRole.MANAGER, engineering, null);
        recruit = saveUser("rec@assignee.test", "Riley Recruit", UserRole.RECRUIT, engineering, manager);
        otherRecruit = saveUser("other@assignee.test", "Olive Other", UserRole.RECRUIT, engineering, manager);
    }

    @Test
    void schemaHasCreatorAndAssigneeAndNoOwnerColumn() {
        List<String> columns = jdbcTemplate.query(
                "select * from tasks where 1 = 0",
                rs -> {
                    List<String> names = new java.util.ArrayList<>();
                    for (int i = 1; i <= rs.getMetaData().getColumnCount(); i++) {
                        names.add(rs.getMetaData().getColumnName(i).toLowerCase());
                    }
                    return names;
                });
        assertThat(columns).contains("creator_id", "assignee_id", "due_date", "estimate_hours")
                .doesNotContain("owner_id");
    }

    @Test
    void recruitCreatedTaskHasCreatorEqualToAssignee() throws Exception {
        mockMvc.perform(post("/api/tasks")
                        .header("Authorization", bearer(recruit))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "entryDate", "2026-12-03",
                                "title", "Read handbook",
                                "description", "Chapters 1-3",
                                "categoryId", category.getId(),
                                "priority", "LOW"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.creatorId").value(recruit.getId().toString()))
                .andExpect(jsonPath("$.assigneeId").value(recruit.getId().toString()))
                .andExpect(jsonPath("$.assigneeName").value("Riley Recruit"))
                .andExpect(jsonPath("$.ownerId").doesNotExist());
    }

    @Test
    void assignedTaskIsScopedByAssigneeAndOnlyCreatorEditsDetails() throws Exception {
        Task assigned = task(manager, recruit, "Assigned by manager", TaskStatus.TODO);
        Task othersTask = task(otherRecruit, otherRecruit, "Other recruit task", TaskStatus.TODO);

        mockMvc.perform(get("/api/tasks").header("Authorization", bearer(recruit)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].title", Matchers.contains("Assigned by manager")))
                .andExpect(jsonPath("$.content[0].creatorName").value("Morgan Manager"));
        mockMvc.perform(get("/api/tasks/" + othersTask.getId()).header("Authorization", bearer(recruit)))
                .andExpect(status().isNotFound());

        // Manager filter matches the assignee, not the creator.
        mockMvc.perform(get("/api/tasks").header("Authorization", bearer(manager))
                        .param("assignee_id", recruit.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].title", Matchers.contains("Assigned by manager")));

        // Assignee advances status but cannot edit creator-controlled fields or delete.
        mockMvc.perform(patch("/api/tasks/" + assigned.getId())
                        .header("Authorization", bearer(recruit))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("title", "Renamed", "version", 0))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("TASK_FIELD_NOT_EDITABLE"));
        mockMvc.perform(patch("/api/tasks/" + assigned.getId())
                        .header("Authorization", bearer(recruit))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Assigned by manager", "status", "IN_PROGRESS", "version", 0))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"));
        mockMvc.perform(delete("/api/tasks/" + assigned.getId()).header("Authorization", bearer(recruit)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("TASK_DELETE_NOT_ALLOWED"));

        // Dashboard and CSV follow the assignee; CSV names the creator when different.
        mockMvc.perform(get("/api/dashboard").header("Authorization", bearer(recruit)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tasks.total").value(1))
                .andExpect(jsonPath("$.recentEntries[0].recruitName").value("Riley Recruit"));
        String csv = mockMvc.perform(get("/api/tasks/export.csv").header("Authorization", bearer(manager))
                        .param("assignee_id", recruit.getId().toString()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(csv).startsWith("Date,Assignee,Created By,Title,")
                .contains("Riley Recruit,Morgan Manager,Assigned by manager");
    }

    @Test
    void draftsAreVisibleOnlyToTheirCreator() throws Exception {
        task(manager, recruit, "Draft by someone else", TaskStatus.DRAFT);
        task(recruit, recruit, "My draft", TaskStatus.DRAFT);

        mockMvc.perform(get("/api/tasks").header("Authorization", bearer(recruit)))
                .andExpect(jsonPath("$.content[*].title", Matchers.contains("My draft")));
        mockMvc.perform(get("/api/dashboard").header("Authorization", bearer(recruit)))
                .andExpect(jsonPath("$.tasks.drafts").value(1));
    }

    @Test
    void taskCodeNoLongerRefersToOwner() throws IOException {
        Path root = Path.of("").toAbsolutePath();
        List<Path> files = Stream.of(
                        "src/main/java/com/onboardingdiary/domain/Task.java",
                        "src/main/java/com/onboardingdiary/dto/TaskResponse.java",
                        "src/main/java/com/onboardingdiary/repository/TaskRepository.java",
                        "src/main/java/com/onboardingdiary/service/TaskService.java",
                        "src/main/java/com/onboardingdiary/service/TaskPermissionPolicy.java",
                        "src/main/java/com/onboardingdiary/controller/TaskController.java",
                        "src/main/java/com/onboardingdiary/export/TaskCsvExporter.java",
                        "../frontend/src/api/tasksApi.ts",
                        "../frontend/src/features/tasks/TaskLogPage.tsx",
                        "../frontend/src/features/tasks/TaskDetailPage.tsx")
                .map(root::resolve)
                .filter(Files::exists)
                .toList();
        assertThat(files).hasSizeGreaterThanOrEqualTo(7);
        for (Path file : files) {
            assertThat(OWNER.matcher(Files.readString(file)).find())
                    .as("%s must not refer to a task owner", file)
                    .isFalse();
        }
    }

    private Task task(User creator, User assignee, String title, TaskStatus status) {
        Task task = new Task();
        task.setCreator(creator);
        task.setAssignee(assignee);
        task.setEntryDate(LocalDate.of(2026, 12, 2));
        task.setTitle(title);
        task.setDescription(title + " description");
        task.setCategory(category);
        task.setPriority(TaskPriority.MEDIUM);
        task.setStatus(status);
        if (status.isPublished()) {
            task.setDepartment(assignee.getDepartment());
            task.setManager(assignee.getManager());
        }
        return taskRepository.saveAndFlush(task);
    }

    private String bearer(User user) {
        return "Bearer " + jwtService.generateToken(user);
    }

    private User saveUser(String email, String name, UserRole role, Department dept, User mgr) {
        User user = new User();
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode("Password123!"));
        user.setName(name);
        user.setRole(role);
        user.setAccountStatus(AccountStatus.ACTIVE);
        user.setDepartment(dept);
        user.setManager(mgr);
        return userRepository.saveAndFlush(user);
    }
}
