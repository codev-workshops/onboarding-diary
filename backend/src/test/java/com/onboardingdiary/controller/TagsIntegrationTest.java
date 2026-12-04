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
import com.onboardingdiary.domain.TaskCategory;
import com.onboardingdiary.domain.User;
import com.onboardingdiary.domain.UserRole;
import com.onboardingdiary.repository.DepartmentRepository;
import com.onboardingdiary.repository.TaskCategoryRepository;
import com.onboardingdiary.repository.UserRepository;
import com.onboardingdiary.security.JwtService;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TagsIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private TaskCategoryRepository taskCategoryRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtService jwtService;

    private Department engineering;
    private TaskCategory training;
    private User admin;
    private User manager;
    private User recruit;
    private String adminToken;
    private String managerToken;
    private String recruitToken;

    @BeforeEach
    void setUp() {
        engineering = departmentRepository.findByCode("ENGINEERING").orElseThrow();
        training = taskCategoryRepository.findByCode("TRAINING").orElseThrow();
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        admin = saveUser("adm-" + suffix + "@tags.test", "Admin", UserRole.ADMIN, null, null);
        manager = saveUser("mgr-" + suffix + "@tags.test", "Manager", UserRole.MANAGER, engineering, null);
        recruit = saveUser("rec-" + suffix + "@tags.test", "Recruit", UserRole.RECRUIT, engineering, manager);
        adminToken = jwtService.generateToken(admin);
        managerToken = jwtService.generateToken(manager);
        recruitToken = jwtService.generateToken(recruit);
    }

    @Test
    void taskAndIssueTagsNormalizeValidateAuditAndExportToCsv() throws Exception {
        // Create task with mixed-case, whitespace, duplicate tags
        String taskBody = mockMvc.perform(post("/api/tasks")
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "entryDate", "2026-12-01",
                                "title", "Tagged task",
                                "description", "With tags",
                                "categoryId", training.getId(),
                                "priority", "HIGH",
                                "initialStatus", "TODO",
                                "tags", List.of("  Git ", "git", "SETUP", "   ")
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tags[0]").value("git"))
                .andExpect(jsonPath("$.tags[1]").value("setup"))
                .andExpect(jsonPath("$.tags.length()").value(2))
                .andReturn().getResponse().getContentAsString();
        JsonNode task = objectMapper.readTree(taskBody);
        String taskId = task.get("id").asText();

        // Update tags replaces the set and writes a Tags audit event
        mockMvc.perform(patch("/api/tasks/" + taskId)
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "version", task.get("version").asLong(),
                                "tags", List.of("setup", "docker")
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tags[0]").value("docker"))
                .andExpect(jsonPath("$.tags[1]").value("setup"));

        mockMvc.perform(get("/api/tasks/" + taskId + "/history")
                        .header("Authorization", "Bearer " + recruitToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.field == 'Tags')].oldValue").value("git, setup"))
                .andExpect(jsonPath("$.content[?(@.field == 'Tags')].newValue").value("docker, setup"));

        // Validation: >30 chars and >20 tags rejected
        mockMvc.perform(post("/api/tasks")
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "entryDate", "2026-12-01",
                                "title", "Long tag",
                                "description", "Desc",
                                "categoryId", training.getId(),
                                "priority", "LOW",
                                "tags", List.of("a".repeat(31))
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_TAG"));

        List<String> tooMany = IntStream.rangeClosed(1, 21).mapToObj(i -> "tag" + i).toList();
        mockMvc.perform(post("/api/issues")
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "entryDate", "2026-12-01",
                                "title", "Too many tags",
                                "description", "Desc",
                                "severity", "LOW",
                                "tags", tooMany
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("TOO_MANY_TAGS"));

        // Task CSV includes semicolon-separated Tags column
        String taskCsv = mockMvc.perform(get("/api/tasks/export.csv")
                        .header("Authorization", "Bearer " + recruitToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(taskCsv).contains("Tags,Checklist,Description");
        assertThat(taskCsv).contains("docker; setup");

        // Issue tags + CSV
        String issueBody = mockMvc.perform(post("/api/issues")
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "entryDate", "2026-12-01",
                                "title", "VPN issue",
                                "description", "Cannot connect",
                                "severity", "HIGH",
                                "initialStatus", "OPEN",
                                "tags", List.of("VPN", "Access")
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tags[0]").value("access"))
                .andExpect(jsonPath("$.tags[1]").value("vpn"))
                .andReturn().getResponse().getContentAsString();
        JsonNode issue = objectMapper.readTree(issueBody);
        String issueCsv = mockMvc.perform(get("/api/issues/export.csv")
                        .header("Authorization", "Bearer " + recruitToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(issueCsv).contains("Tags,Description,Resolution Notes");
        assertThat(issueCsv).contains("access; vpn");
        assertThat(issue.get("tags").size()).isEqualTo(2);
    }

    @Test
    void managerAssignedTaskTagsEditableOnlyByCreatorAndSuggestionsFollowEditScope() throws Exception {
        // Manager assigns a task with tag "onboarding"
        String mgrTaskBody = mockMvc.perform(post("/api/tasks")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "entryDate", "2026-12-01",
                                "title", "Manager task",
                                "description", "Assigned",
                                "categoryId", training.getId(),
                                "priority", "MEDIUM",
                                "assigneeId", recruit.getId(),
                                "tags", List.of("onboarding", "security")
                        ))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        JsonNode mgrTask = objectMapper.readTree(mgrTaskBody);

        // Recruit assignee cannot edit tags on Manager-assigned task
        mockMvc.perform(patch("/api/tasks/" + mgrTask.get("id").asText())
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "version", mgrTask.get("version").asLong(),
                                "tags", List.of("hacked")
                        ))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("TASK_FIELD_NOT_EDITABLE"));

        // Manager creator CAN edit tags
        mockMvc.perform(patch("/api/tasks/" + mgrTask.get("id").asText())
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "version", mgrTask.get("version").asLong(),
                                "tags", List.of("onboarding", "compliance")
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tags[0]").value("compliance"))
                .andExpect(jsonPath("$.tags[1]").value("onboarding"));

        // Recruit creates an issue with tag "onboard-vpn" and note with "onboard-note"
        mockMvc.perform(post("/api/issues")
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "entryDate", "2026-12-01",
                                "title", "Issue",
                                "description", "Desc",
                                "severity", "MEDIUM",
                                "tags", List.of("onboard-vpn")
                        ))))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/api/notes")
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "entryDate", "2026-12-01",
                                "title", "Note",
                                "content", "Content",
                                "tags", List.of("onboard-note")
                        ))))
                .andExpect(status().isCreated());

        // Suggestions for Recruit: only tags on records Recruit can edit (not Manager's "onboarding")
        mockMvc.perform(get("/api/tags/suggest").param("prefix", "onboard")
                        .header("Authorization", "Bearer " + recruitToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0]").value("onboard-note"))
                .andExpect(jsonPath("$[1]").value("onboard-vpn"));

        // Suggestions for Manager: only tags on Manager-created tasks
        mockMvc.perform(get("/api/tags/suggest").param("prefix", "onboard")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0]").value("onboarding"));

        // Suggestions for Admin: empty (Admin cannot edit record details)
        mockMvc.perform(get("/api/tags/suggest").param("prefix", "onboard")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void multiTagFilterAnyAndAllWorksAcrossTasksBoardIssuesAndNotes() throws Exception {
        // Tasks: t1=[alpha, beta], t2=[alpha], t3=[gamma]
        createTask("T1", List.of("alpha", "beta"));
        createTask("T2", List.of("alpha"));
        createTask("T3", List.of("gamma"));

        // Tasks list ANY (default)
        mockMvc.perform(get("/api/tasks").param("tags", "alpha,beta")
                        .header("Authorization", "Bearer " + recruitToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));

        // Tasks list ALL
        mockMvc.perform(get("/api/tasks").param("tags", "alpha,beta").param("tag_match", "ALL")
                        .header("Authorization", "Bearer " + recruitToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].title").value("T1"));

        // Task Board ALL
        mockMvc.perform(get("/api/tasks/board").param("tags", "alpha,beta").param("tag_match", "ALL")
                        .header("Authorization", "Bearer " + recruitToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.columns[?(@.status == 'TODO')].total").value(1));

        // Issues: i1=[alpha, beta], i2=[beta]
        createIssue("I1", List.of("alpha", "beta"));
        createIssue("I2", List.of("beta"));

        mockMvc.perform(get("/api/issues").param("tags", "alpha,beta").param("tag_match", "ANY")
                        .header("Authorization", "Bearer " + recruitToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));

        mockMvc.perform(get("/api/issues").param("tags", "alpha,beta").param("tag_match", "ALL")
                        .header("Authorization", "Bearer " + recruitToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].title").value("I1"));

        // Notes: n1=[alpha, beta], n2=[alpha]
        createNote("N1", List.of("alpha", "beta"));
        createNote("N2", List.of("alpha"));

        mockMvc.perform(get("/api/notes").param("tags", "alpha,beta").param("tag_match", "ALL")
                        .header("Authorization", "Bearer " + recruitToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].title").value("N1"));

        // Legacy Notes single tag= alias still works
        mockMvc.perform(get("/api/notes").param("tag", "beta")
                        .header("Authorization", "Bearer " + recruitToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].title").value("N1"));
    }

    @Test
    void accentedTagPairsSaveAsDistinctTagsAcrossDatabases() throws Exception {
        createTask("Accented Task", List.of("resume", "résumé"));
        createIssue("Accented Issue", List.of("resume", "résumé"));

        mockMvc.perform(get("/api/tasks").param("tags", "resume,résumé").param("tag_match", "ALL")
                        .header("Authorization", "Bearer " + recruitToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].tags.length()").value(2));

        mockMvc.perform(get("/api/issues").param("tags", "resume,résumé").param("tag_match", "ALL")
                        .header("Authorization", "Bearer " + recruitToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].tags.length()").value(2));
    }

    private void createTask(String title, List<String> tags) throws Exception {
        mockMvc.perform(post("/api/tasks")
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "entryDate", "2026-12-01",
                                "title", title,
                                "description", "Desc",
                                "categoryId", training.getId(),
                                "priority", "MEDIUM",
                                "initialStatus", "TODO",
                                "tags", tags
                        ))))
                .andExpect(status().isCreated());
    }

    private void createIssue(String title, List<String> tags) throws Exception {
        mockMvc.perform(post("/api/issues")
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "entryDate", "2026-12-01",
                                "title", title,
                                "description", "Desc",
                                "severity", "MEDIUM",
                                "initialStatus", "OPEN",
                                "tags", tags
                        ))))
                .andExpect(status().isCreated());
    }

    private void createNote(String title, List<String> tags) throws Exception {
        mockMvc.perform(post("/api/notes")
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "entryDate", "2026-12-01",
                                "title", title,
                                "content", "Body",
                                "tags", tags
                        ))))
                .andExpect(status().isCreated());
    }

    private User saveUser(String email, String name, UserRole role, Department dept, User mgr) {
        User u = new User();
        u.setEmail(email);
        u.setName(name);
        u.setPasswordHash(passwordEncoder.encode("Password123!"));
        u.setRole(role);
        u.setAccountStatus(AccountStatus.ACTIVE);
        u.setDepartment(dept);
        u.setManager(mgr);
        return userRepository.saveAndFlush(u);
    }
}
