package com.onboardingdiary.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.onboardingdiary.config.BusinessTime;
import com.onboardingdiary.domain.AccountStatus;
import com.onboardingdiary.domain.DiaryEntityType;
import com.onboardingdiary.domain.Department;
import com.onboardingdiary.domain.TaskCategory;
import com.onboardingdiary.domain.User;
import com.onboardingdiary.domain.UserRole;
import com.onboardingdiary.repository.AuditEventRepository;
import com.onboardingdiary.repository.CommentRepository;
import com.onboardingdiary.repository.DepartmentRepository;
import com.onboardingdiary.repository.IssueRepository;
import com.onboardingdiary.repository.TaskCategoryRepository;
import com.onboardingdiary.repository.TaskIssueLinkRepository;
import com.onboardingdiary.repository.TaskRepository;
import com.onboardingdiary.repository.TimeEntryRepository;
import com.onboardingdiary.repository.UserRepository;
import com.onboardingdiary.security.JwtService;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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

/** US-63 due dates, estimates, overdue and time entries. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TimeEntryIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private TaskCategoryRepository taskCategoryRepository;
    @Autowired private TaskRepository taskRepository;
    @Autowired private IssueRepository issueRepository;
    @Autowired private TaskIssueLinkRepository linkRepository;
    @Autowired private TimeEntryRepository timeEntryRepository;
    @Autowired private CommentRepository commentRepository;
    @Autowired private AuditEventRepository auditEventRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtService jwtService;
    @Autowired private BusinessTime businessTime;

    private TaskCategory category;
    private User admin;
    private User manager;
    private User recruit;
    private User otherRecruit;
    private LocalDate today;

    @BeforeEach
    void setUp() {
        cleanUp();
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
        admin = userRepository.findByEmailIgnoreCase("admin@onboardingdiary.local").orElseThrow();
        manager = saveUser("mgr@time.test", "Morgan Manager", UserRole.MANAGER, engineering, null);
        recruit = saveUser("rec@time.test", "Riley Recruit", UserRole.RECRUIT, engineering, manager);
        otherRecruit = saveUser("rec2@time.test", "Sam Recruit", UserRole.RECRUIT, engineering, manager);
        today = businessTime.today();
    }

    @AfterEach
    void cleanUp() {
        auditEventRepository.deleteAll();
        commentRepository.deleteAll();
        timeEntryRepository.deleteAll();
        linkRepository.deleteAll();
        taskRepository.deleteAll();
        issueRepository.deleteAll();
    }

    @Test
    void assigneeLogsTimeAndTheTaskShowsTheTotal() throws Exception {
        String taskId = send(post("/api/tasks"), recruit, taskBody("TODO")).get("id").asText();
        JsonNode first = send(post("/api/tasks/{id}/time-entries", taskId), recruit,
                Map.of("entryDate", today.toString(), "minutes", 90, "note", " Pairing "));
        assertThat(first.get("note").asText()).isEqualTo("Pairing");
        assertThat(first.get("canModify").asBoolean()).isTrue();
        send(post("/api/tasks/{id}/time-entries", taskId), recruit, Map.of("entryDate", today.toString(), "minutes", 30));

        assertThat(send(get("/api/tasks/{id}", taskId), manager, null).get("timeSpentMinutes").asLong()).isEqualTo(120);
        assertThat(send(get("/api/tasks"), manager, null).get("content").get(0).get("timeSpentMinutes").asLong())
                .isEqualTo(120);
        JsonNode list = send(get("/api/tasks/{id}/time-entries", taskId), manager, null);
        assertThat(list).hasSize(2);
        assertThat(list.get(0).get("canModify").asBoolean()).isFalse();
        assertThat(rows("tasks", taskId, manager)).contains("Time entry: null -> " + today + " · 1h 30m · Pairing");

        expect(post("/api/tasks/{id}/time-entries", taskId), manager,
                Map.of("entryDate", today.toString(), "minutes", 10), 403);
        expect(get("/api/tasks/{id}/time-entries", taskId), otherRecruit, null, 404);
        expect(post("/api/tasks/{id}/time-entries", taskId), recruit,
                Map.of("entryDate", today.toString(), "minutes", 0), 400);
    }

    @Test
    void authorEditsAndDeletesOwnEntriesUntilTheTaskIsCompleted() throws Exception {
        JsonNode task = send(post("/api/tasks"), recruit, taskBody("TODO"));
        String taskId = task.get("id").asText();
        JsonNode entry = send(post("/api/tasks/{id}/time-entries", taskId), recruit,
                Map.of("entryDate", today.toString(), "minutes", 45));
        String entryId = entry.get("id").asText();

        expect(patch("/api/time-entries/{id}", entryId), recruit,
                Map.of("entryDate", today.toString(), "minutes", 60, "version", version(entry) + 1), 409);
        entry = send(patch("/api/time-entries/{id}", entryId), recruit,
                Map.of("entryDate", today.toString(), "minutes", 60, "version", version(entry)));
        assertThat(entry.get("minutes").asInt()).isEqualTo(60);
        assertThat(rows("tasks", taskId, recruit)).contains("Time entry: " + today + " · 45m -> " + today + " · 1h");

        String second = send(post("/api/tasks/{id}/time-entries", taskId), recruit,
                Map.of("entryDate", today.toString(), "minutes", 15)).get("id").asText();
        mockMvc.perform(delete("/api/time-entries/{id}", second).param("version", "0")
                        .header("Authorization", bearer(recruit)))
                .andExpect(status().isNoContent());
        assertThat(rows("tasks", taskId, recruit)).contains("Time entry: " + today + " · 15m -> null");

        task = send(get("/api/tasks/{id}", taskId), recruit, null);
        task = send(patch("/api/tasks/{id}", taskId), recruit, Map.of("status", "IN_PROGRESS", "version", version(task)));
        send(patch("/api/tasks/{id}", taskId), recruit, Map.of("status", "COMPLETED", "version", version(task)));
        expect(post("/api/tasks/{id}/time-entries", taskId), recruit,
                Map.of("entryDate", today.toString(), "minutes", 5), 400);
        expect(patch("/api/time-entries/{id}", entryId), recruit,
                Map.of("entryDate", today.toString(), "minutes", 5, "version", version(entry)), 400);
        assertThat(send(get("/api/tasks/{id}/time-entries", taskId), recruit, null).get(0).get("canModify").asBoolean())
                .isFalse();
    }

    @Test
    void timeEntriesKeepAManagerTaskFromBeingDeletedButGoWithADeletedDraft() throws Exception {
        Map<String, Object> body = taskBody(null);
        body.put("assigneeId", recruit.getId().toString());
        JsonNode task = send(post("/api/tasks"), manager, body);
        String taskId = task.get("id").asText();
        send(post("/api/tasks/{id}/time-entries", taskId), recruit, Map.of("entryDate", today.toString(), "minutes", 5));
        mockMvc.perform(delete("/api/tasks/{id}", taskId).param("version", String.valueOf(version(task)))
                        .header("Authorization", bearer(manager)))
                .andExpect(status().isConflict());

        JsonNode draft = send(post("/api/tasks"), recruit, taskBody("DRAFT"));
        String draftId = draft.get("id").asText();
        send(post("/api/tasks/{id}/time-entries", draftId), recruit, Map.of("entryDate", today.toString(), "minutes", 5));
        mockMvc.perform(delete("/api/tasks/{id}", draftId).param("version", String.valueOf(version(draft)))
                        .header("Authorization", bearer(recruit)))
                .andExpect(status().isNoContent());
        assertThat(timeEntryRepository.count()).isEqualTo(1);
    }

    @Test
    void dueDatesDriveOverdueAndOnlyTheCreatorEditsThem() throws Exception {
        Map<String, Object> late = taskBody("TODO");
        late.put("dueDate", today.minusDays(1).toString());
        late.put("estimateHours", 2.5);
        JsonNode overdue = send(post("/api/tasks"), recruit, late);
        assertThat(overdue.get("overdue").asBoolean()).isTrue();
        assertThat(overdue.get("estimateHours").decimalValue()).isEqualByComparingTo("2.5");
        Map<String, Object> dueToday = taskBody("TODO");
        dueToday.put("dueDate", today.toString());
        assertThat(send(post("/api/tasks"), recruit, dueToday).get("overdue").asBoolean()).isFalse();

        JsonNode filtered = send(get("/api/tasks").param("overdue", "true"), manager, null);
        assertThat(filtered.get("totalElements").asLong()).isEqualTo(1);
        assertThat(filtered.get("content").get(0).get("id").asText()).isEqualTo(overdue.get("id").asText());

        String id = overdue.get("id").asText();
        JsonNode cleared = send(patch("/api/tasks/{id}", id), recruit,
                Map.of("clearDueDate", true, "version", version(overdue)));
        assertThat(cleared.get("dueDate").isNull()).isTrue();
        assertThat(cleared.get("overdue").asBoolean()).isFalse();
        assertThat(rows("tasks", id, recruit)).contains("Due date: " + today.minusDays(1) + " -> null");

        Map<String, Object> assigned = taskBody(null);
        assigned.put("assigneeId", recruit.getId().toString());
        JsonNode managerTask = send(post("/api/tasks"), manager, assigned);
        expect(patch("/api/tasks/{id}", managerTask.get("id").asText()), recruit,
                Map.of("dueDate", today.toString(), "version", version(managerTask)), 403);
        JsonNode updated = send(patch("/api/tasks/{id}", managerTask.get("id").asText()), manager,
                Map.of("dueDate", today.toString(), "estimateHours", 1, "version", version(managerTask)));
        assertThat(updated.get("dueDate").asText()).isEqualTo(today.toString());
    }

    @Test
    void taskCsvHasDueEstimateAndTimeSpentColumns() throws Exception {
        Map<String, Object> body = taskBody("TODO");
        body.put("dueDate", today.toString());
        body.put("estimateHours", 1.5);
        String taskId = send(post("/api/tasks"), recruit, body).get("id").asText();
        send(post("/api/tasks/{id}/time-entries", taskId), recruit, Map.of("entryDate", today.toString(), "minutes", 45));

        String csv = mockMvc.perform(get("/api/tasks/export.csv").header("Authorization", bearer(recruit)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String[] lines = csv.split("\r?\n");
        assertThat(lines[0]).contains("Status,Due Date,Estimate (h),Time Spent (h),Tags,Checklist,Description");
        assertThat(lines[1]).contains("To Do," + today + ",1.5,0.75,");
    }

    private void expect(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
                        User user, Object body, int expected) throws Exception {
        request.header("Authorization", bearer(user));
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body));
        }
        mockMvc.perform(request).andExpect(status().is(expected));
    }

    private Map<String, Object> taskBody(String status) {
        Map<String, Object> body = new HashMap<>();
        body.put("entryDate", today.toString());
        body.put("title", "Read the handbook");
        body.put("description", "All chapters");
        body.put("categoryId", category.getId().toString());
        body.put("priority", "MEDIUM");
        if (status != null) {
            body.put("initialStatus", status);
        }
        return body;
    }

    private List<String> rows(String parent, String id, User user) throws Exception {
        List<String> rows = new ArrayList<>();
        history(parent, id, user).get("content").forEach(row -> rows.add(row.get("field").asText() + ": "
                + text(row.get("oldValue")) + " -> " + text(row.get("newValue"))));
        return rows;
    }

    private static String text(JsonNode node) {
        return node == null || node.isNull() ? "null" : node.asText();
    }

    private JsonNode history(String parent, String id, User user) throws Exception {
        return send(get("/api/{parent}/{id}/history", parent, id), user, null);
    }

    private JsonNode send(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
                          User user, Object body) throws Exception {
        request.header("Authorization", bearer(user));
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body));
        }
        String response = mockMvc.perform(request)
                .andExpect(result -> assertThat(result.getResponse().getStatus())
                        .as(result.getResponse().getContentAsString()).isBetween(200, 299))
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response);
    }

    private static long version(JsonNode node) {
        return node.get("version").asLong();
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
