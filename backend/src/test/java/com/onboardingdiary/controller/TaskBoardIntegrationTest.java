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
import com.onboardingdiary.repository.AdditionalNoteRepository;
import com.onboardingdiary.repository.AuditEventRepository;
import com.onboardingdiary.repository.CommentRepository;
import com.onboardingdiary.repository.DepartmentRepository;
import com.onboardingdiary.repository.FeedbackRepository;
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

/** US-64 Task Board. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TaskBoardIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private TaskCategoryRepository taskCategoryRepository;
    @Autowired private TaskRepository taskRepository;
    @Autowired private IssueRepository issueRepository;
    @Autowired private FeedbackRepository feedbackRepository;
    @Autowired private AdditionalNoteRepository noteRepository;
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
        manager = saveUser("mgr@board.test", "Morgan Manager", UserRole.MANAGER, engineering, null);
        recruit = saveUser("rec@board.test", "Riley Recruit", UserRole.RECRUIT, engineering, manager);
        otherRecruit = saveUser("rec2@board.test", "Sam Recruit", UserRole.RECRUIT, engineering, manager);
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
        feedbackRepository.deleteAll();
        noteRepository.deleteAll();
    }

    @Test
    void recruitBoardGroupsByStatusWithPrivateDraftsAndPriorityThenDueOrder() throws Exception {
        create(recruit, "TODO", "Low none", "LOW", null);
        create(recruit, "TODO", "High late", "HIGH", today.plusDays(5));
        create(recruit, "TODO", "High soon", "HIGH", today.plusDays(1));
        create(recruit, "TODO", "Medium none", "MEDIUM", null);
        create(recruit, "TODO", "High none", "HIGH", null);
        create(recruit, "DRAFT", "My draft", "LOW", null);
        create(otherRecruit, "TODO", "Not mine", "HIGH", null);

        JsonNode board = send(get("/api/tasks/board"), recruit, null);
        assertThat(statuses(board)).containsExactly("DRAFT", "TODO", "IN_PROGRESS", "BLOCKED", "COMPLETED");
        assertThat(titles(column(board, "TODO")))
                .containsExactly("High soon", "High late", "High none", "Medium none", "Low none");
        assertThat(column(board, "TODO").get("total").asLong()).isEqualTo(5);
        assertThat(titles(column(board, "DRAFT"))).containsExactly("My draft");

        JsonNode capped = send(get("/api/tasks/board").param("limit", "2").param("status", "TODO"), recruit, null);
        assertThat(statuses(capped)).containsExactly("TODO");
        assertThat(titles(column(capped, "TODO"))).containsExactly("High soon", "High late");
        assertThat(column(capped, "TODO").get("total").asLong()).isEqualTo(5);

        JsonNode next = send(get("/api/tasks/board").param("limit", "2").param("page", "2").param("status", "TODO"),
                recruit, null);
        assertThat(titles(column(next, "TODO"))).containsExactly("Low none");
    }

    @Test
    void managerAndAdminBoardsHideDraftsAndShareTheTaskLogFilters() throws Exception {
        create(recruit, "TODO", "Riley late", "MEDIUM", today.minusDays(1));
        create(recruit, "DRAFT", "Riley draft", "MEDIUM", null);
        create(otherRecruit, "TODO", "Sam task", "MEDIUM", null);

        JsonNode managerBoard = send(get("/api/tasks/board"), manager, null);
        assertThat(statuses(managerBoard)).containsExactly("TODO", "IN_PROGRESS", "BLOCKED", "COMPLETED");
        assertThat(column(managerBoard, "TODO").get("total").asLong()).isEqualTo(2);

        JsonNode filtered = send(get("/api/tasks/board").param("assignee_id", recruit.getId().toString()), admin, null);
        assertThat(titles(column(filtered, "TODO"))).containsExactly("Riley late");
        JsonNode overdue = send(get("/api/tasks/board").param("overdue", "true"), admin, null);
        assertThat(titles(column(overdue, "TODO"))).containsExactly("Riley late");
        assertThat(column(overdue, "TODO").get("tasks").get(0).get("overdue").asBoolean()).isTrue();

        User outsider = saveUser("mgr2@board.test", "Other Manager", UserRole.MANAGER,
                departmentRepository.findByCode("ENGINEERING").orElseThrow(), null);
        assertThat(column(send(get("/api/tasks/board"), outsider, null), "TODO").get("total").asLong()).isZero();
    }

    private void create(User user, String status, String title, String priority, LocalDate due) throws Exception {
        Map<String, Object> body = taskBody(status);
        body.put("title", title);
        body.put("priority", priority);
        if (due != null) {
            body.put("dueDate", due.toString());
        }
        send(post("/api/tasks"), user, body);
    }

    private static List<String> statuses(JsonNode board) {
        List<String> statuses = new ArrayList<>();
        board.get("columns").forEach(c -> statuses.add(c.get("status").asText()));
        return statuses;
    }

    private static JsonNode column(JsonNode board, String status) {
        for (JsonNode c : board.get("columns")) {
            if (c.get("status").asText().equals(status)) {
                return c;
            }
        }
        throw new AssertionError("No column " + status);
    }

    private static List<String> titles(JsonNode column) {
        List<String> titles = new ArrayList<>();
        column.get("tasks").forEach(t -> titles.add(t.get("title").asText()));
        return titles;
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
