package com.onboardingdiary.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.onboardingdiary.domain.AccountStatus;
import com.onboardingdiary.domain.DiaryEntityType;
import com.onboardingdiary.domain.Department;
import com.onboardingdiary.domain.TaskCategory;
import com.onboardingdiary.domain.User;
import com.onboardingdiary.domain.UserRole;
import com.onboardingdiary.repository.AdditionalNoteRepository;
import com.onboardingdiary.repository.AuditEventRepository;
import com.onboardingdiary.repository.CommentRepository;
import com.onboardingdiary.repository.DepartmentRepository;
import com.onboardingdiary.repository.FeedbackRepository;
import com.onboardingdiary.repository.IssueRepository;
import com.onboardingdiary.repository.TaskCategoryRepository;
import com.onboardingdiary.repository.TaskIssueLinkRepository;
import com.onboardingdiary.repository.TaskRepository;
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

/** US-62 field-level history: capture across record types, automatic transitions, draft privacy, cleanup. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class HistoryIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private TaskCategoryRepository taskCategoryRepository;
    @Autowired private TaskRepository taskRepository;
    @Autowired private IssueRepository issueRepository;
    @Autowired private TaskIssueLinkRepository linkRepository;
    @Autowired private FeedbackRepository feedbackRepository;
    @Autowired private AdditionalNoteRepository noteRepository;
    @Autowired private CommentRepository commentRepository;
    @Autowired private AuditEventRepository auditEventRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtService jwtService;

    private TaskCategory category;
    private User admin;
    private User manager;
    private User otherManager;
    private User recruit;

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
        manager = saveUser("mgr@history.test", "Morgan Manager", UserRole.MANAGER, engineering, null);
        otherManager = saveUser("mgr2@history.test", "Nadia Manager", UserRole.MANAGER, engineering, null);
        recruit = saveUser("rec@history.test", "Riley Recruit", UserRole.RECRUIT, engineering, manager);
    }

    @AfterEach
    void cleanUp() {
        auditEventRepository.deleteAll();
        commentRepository.deleteAll();
        linkRepository.deleteAll();
        taskRepository.deleteAll();
        issueRepository.deleteAll();
        feedbackRepository.deleteAll();
        noteRepository.deleteAll();
        taskCategoryRepository.findByCode("HISTORY_DEPT_TRAINING").ifPresent(taskCategoryRepository::delete);
    }

    @Test
    void draftTimeTaskHistoryIsVisibleOnlyToItsCreator() throws Exception {
        JsonNode task = send(post("/api/tasks"), recruit, taskBody("DRAFT"));
        String id = task.get("id").asText();
        task = send(patch("/api/tasks/{id}", id), recruit, Map.of("title", "Read the handbook v2", "version", version(task)));
        send(patch("/api/tasks/{id}", id), recruit,
                Map.of("status", "TODO", "priority", "HIGH", "version", version(task)));

        assertThat(rows("tasks", id, recruit)).containsExactlyInAnyOrder(
                "Status: Draft -> To Do",
                "Priority: Medium -> High",
                "Title: Read the handbook -> Read the handbook v2",
                "Created: null -> Read the handbook");
        assertThat(rows("tasks", id, manager)).containsExactly("Status: Draft -> To Do");
        assertThat(rows("tasks", id, admin)).containsExactly("Status: Draft -> To Do");
        mockMvc.perform(get("/api/tasks/{id}/history", id).header("Authorization", bearer(otherManager)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("TASK_NOT_FOUND"));

        JsonNode page = history("tasks", id, recruit);
        assertThat(page.get("content").get(0).get("actorName").asText()).isEqualTo("Riley Recruit");
        assertThat(page.get("content").get(0).get("actorRole").asText()).isEqualTo("RECRUIT");
        assertThat(page.get("totalElements").asLong()).isEqualTo(4);
    }

    @Test
    void linksAndAutomaticBlockingAreRecordedUnderTheTriggeringUser() throws Exception {
        JsonNode task = send(post("/api/tasks"), recruit, taskBody("TODO"));
        String taskId = task.get("id").asText();
        JsonNode issue = send(post("/api/issues"), recruit, Map.of("entryDate", LocalDate.now().toString(),
                "title", "VPN broken", "description", "No VPN", "severity", "HIGH", "initialStatus", "OPEN"));
        String issueId = issue.get("id").asText();

        task = send(post("/api/tasks/{id}/links", taskId), recruit, Map.of("issueId", issueId, "version", version(task)));
        assertThat(task.get("status").asText()).isEqualTo("BLOCKED");
        assertThat(rows("tasks", taskId, manager)).contains("Linked issue: null -> VPN broken", "Status: To Do -> Blocked");
        assertThat(rows("issues", issueId, manager)).contains("Linked task: null -> Read the handbook");

        issue = send(get("/api/issues/{id}", issueId), recruit, null);
        send(patch("/api/issues/{id}", issueId), recruit,
                Map.of("status", "RESOLVED", "resolutionNotes", "Fixed", "version", version(issue)));
        JsonNode latest = history("tasks", taskId, manager).get("content").get(0);
        assertThat(latest.get("field").asText()).isEqualTo("Status");
        assertThat(latest.get("oldValue").asText()).isEqualTo("Blocked");
        assertThat(latest.get("newValue").asText()).isEqualTo("In Progress");
        assertThat(latest.get("actorId").asText()).isEqualTo(recruit.getId().toString());
        assertThat(rows("issues", issueId, manager)).contains("Status: Open -> Resolved", "Resolution notes: null -> Fixed");
    }

    @Test
    void commentAddEditAndDeleteAreRecordedOnTheParent() throws Exception {
        String taskId = send(post("/api/tasks"), recruit, taskBody("TODO")).get("id").asText();
        JsonNode comment = send(post("/api/tasks/{id}/comments", taskId), recruit, Map.of("body", "First"));
        String commentId = comment.get("id").asText();
        comment = send(patch("/api/comments/{id}", commentId), recruit, Map.of("body", "Second", "version", version(comment)));
        mockMvc.perform(delete("/api/comments/{id}", commentId).param("version", String.valueOf(version(comment)))
                        .header("Authorization", bearer(recruit)))
                .andExpect(status().isNoContent());

        assertThat(rows("tasks", taskId, manager)).startsWith(
                "Comment: Second -> null", "Comment: First -> Second", "Comment: null -> First");
    }

    @Test
    void managerAcknowledgementRecordsTheCommentAndTheClosure() throws Exception {
        JsonNode feedback = send(post("/api/feedback"), recruit, Map.of("entryDate", LocalDate.now().toString(),
                "subject", "Great buddy", "type", "POSITIVE", "details", "Thanks", "initialStatus", "SUBMITTED"));
        String id = feedback.get("id").asText();
        send(post("/api/feedback/{id}/acknowledge", id), manager, Map.of("comment", "Noted", "version", version(feedback)));

        JsonNode content = history("feedback", id, admin).get("content");
        List<String> rows = rows("feedback", id, admin);
        assertThat(rows).contains("Comment: null -> Noted", "Status: Submitted -> Closed");
        assertThat(rows).contains("Created: null -> Great buddy").hasSize(3);
        content.forEach(row -> {
            if (!"Created".equals(row.get("field").asText())) {
                assertThat(row.get("actorName").asText()).isEqualTo("Morgan Manager");
            }
        });

        manager.setRole(UserRole.ADMIN);
        userRepository.saveAndFlush(manager);
        history("feedback", id, admin).get("content").forEach(row -> {
            if ("Morgan Manager".equals(row.get("actorName").asText())) {
                assertThat(row.get("actorRole").asText()).isEqualTo("MANAGER");
            }
        });
    }

    @Test
    void privateNoteHistoryStaysPrivateAfterSharing() throws Exception {
        JsonNode note = send(post("/api/notes"), recruit, Map.of("entryDate", LocalDate.now().toString(),
                "title", "Ideas", "content", "Secret draft", "tags", List.of()));
        String id = note.get("id").asText();
        note = send(patch("/api/notes/{id}", id), recruit, Map.of("content", "Polished", "version", version(note)));
        send(post("/api/notes/{id}/share", id), recruit, Map.of("version", version(note)));

        assertThat(rows("notes", id, manager)).containsExactly("Status: Private -> Shared");
        assertThat(rows("notes", id, recruit)).hasSize(3).contains("Content: Secret draft -> Polished");
    }

    @Test
    void deletingADraftRemovesItsHistory() throws Exception {
        JsonNode task = send(post("/api/tasks"), recruit, taskBody("DRAFT"));
        String id = task.get("id").asText();
        assertThat(rows("tasks", id, recruit)).hasSize(1);
        mockMvc.perform(delete("/api/tasks/{id}", id).param("version", String.valueOf(version(task)))
                        .header("Authorization", bearer(recruit)))
                .andExpect(status().isNoContent());
        assertThat(auditEventRepository.findHistory(DiaryEntityType.TASK, UUID.fromString(id), true,
                org.springframework.data.domain.Pageable.unpaged()).getTotalElements()).isZero();
    }

    @Test
    void deletingALinkedDraftRecordsTheUnlinkOnTheSurvivingIssue() throws Exception {
        JsonNode task = send(post("/api/tasks"), recruit, taskBody("DRAFT"));
        String taskId = task.get("id").asText();
        String issueId = send(post("/api/issues"), recruit, Map.of("entryDate", LocalDate.now().toString(),
                "title", "VPN broken", "description", "No VPN", "severity", "HIGH", "initialStatus", "OPEN"))
                .get("id").asText();
        task = send(post("/api/tasks/{id}/links", taskId), recruit, Map.of("issueId", issueId, "version", version(task)));
        mockMvc.perform(delete("/api/tasks/{id}", taskId).param("version", String.valueOf(version(task)))
                        .header("Authorization", bearer(recruit)))
                .andExpect(status().isNoContent());

        assertThat(rows("issues", issueId, recruit)).startsWith(
                "Linked task: Read the handbook -> null", "Linked task: null -> Read the handbook");
        assertThat(rows("issues", issueId, manager)).noneMatch(row -> row.startsWith("Linked task"));
    }

    @Test
    void switchingToASameNamedDepartmentCategoryIsRecorded() throws Exception {
        TaskCategory local = new TaskCategory();
        local.setCode("HISTORY_DEPT_TRAINING");
        local.setName(category.getName());
        local.setDepartment(departmentRepository.findByCode("ENGINEERING").orElseThrow());
        local = taskCategoryRepository.saveAndFlush(local);
        JsonNode task = send(post("/api/tasks"), recruit, taskBody("TODO"));
        send(patch("/api/tasks/{id}", task.get("id").asText()), recruit,
                Map.of("categoryId", local.getId().toString(), "version", version(task)));

        assertThat(rows("tasks", task.get("id").asText(), manager)).contains(
                "Category: " + category.getName() + " -> " + category.getName() + " (Engineering)");
    }

    @Test
    void savingAnUnchangedCommentRecordsNoEdit() throws Exception {
        String taskId = send(post("/api/tasks"), recruit, taskBody("TODO")).get("id").asText();
        JsonNode comment = send(post("/api/tasks/{id}/comments", taskId), recruit, Map.of("body", "Same"));
        send(patch("/api/comments/{id}", comment.get("id").asText()), recruit,
                Map.of("body", "  Same ", "version", version(comment)));

        assertThat(rows("tasks", taskId, recruit)).filteredOn(row -> row.startsWith("Comment"))
                .containsExactly("Comment: null -> Same");
    }

    private Map<String, Object> taskBody(String status) {
        Map<String, Object> body = new HashMap<>();
        body.put("entryDate", LocalDate.now().toString());
        body.put("title", "Read the handbook");
        body.put("description", "All chapters");
        body.put("categoryId", category.getId().toString());
        body.put("priority", "MEDIUM");
        body.put("initialStatus", status);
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
