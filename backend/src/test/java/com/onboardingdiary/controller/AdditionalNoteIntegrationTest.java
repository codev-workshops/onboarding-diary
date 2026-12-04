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
import com.onboardingdiary.domain.User;
import com.onboardingdiary.domain.UserRole;
import com.onboardingdiary.repository.AuditEventRepository;
import com.onboardingdiary.repository.AdditionalNoteRepository;
import com.onboardingdiary.repository.DepartmentRepository;
import com.onboardingdiary.repository.FeedbackRepository;
import com.onboardingdiary.repository.IssueRepository;
import com.onboardingdiary.repository.TaskRepository;
import com.onboardingdiary.repository.UserRepository;
import java.time.Instant;
import java.util.ArrayList;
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

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdditionalNoteIntegrationTest {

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
    private TaskRepository taskRepository;

    @Autowired
    private IssueRepository issueRepository;

    @Autowired
    private FeedbackRepository feedbackRepository;

    @Autowired
    private AdditionalNoteRepository noteRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private Department engineering;
    private String adminToken;
    private String managerToken;
    private String otherManagerToken;
    private String recruitToken;
    private User managerUser;

    @BeforeEach
    void setUp() throws Exception {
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

        engineering = departmentRepository.findAll().stream()
                .filter(d -> d.getName().equalsIgnoreCase("Engineering"))
                .findFirst()
                .orElseThrow();

        managerUser = createUser("Maya Manager", "maya.notemgr@example.com", UserRole.MANAGER, engineering, null);
        createUser("Other Manager", "other.notemgr@example.com", UserRole.MANAGER, engineering, null);
        createUser("Rohan Recruit", "rohan.noterec@example.com", UserRole.RECRUIT, engineering, managerUser);

        adminToken = login("admin@onboardingdiary.local", "Admin123!");
        managerToken = login("maya.notemgr@example.com", "Password123!");
        otherManagerToken = login("other.notemgr@example.com", "Password123!");
        recruitToken = login("rohan.noterec@example.com", "Password123!");
    }

    @Test
    void noteLifecycleShareCloseTagValidationAndGuardsWork() throws Exception {
        // Create PRIVATE note with tags requiring trim, lowercase, and deduplication
        MvcResult created = mockMvc.perform(post("/api/notes")
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "entryDate", "2026-12-03",
                                "title", "Architecture notes",
                                "content", "Key service boundaries and Liquibase setup.",
                                "tags", List.of("  Backend ", "backend", "Liquibase", "")
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PRIVATE"))
                .andExpect(jsonPath("$.managerId").isEmpty())
                .andExpect(jsonPath("$.tags.length()").value(2))
                .andExpect(jsonPath("$.tags[0]").value("backend"))
                .andExpect(jsonPath("$.tags[1]").value("liquibase"))
                .andReturn();

        JsonNode createdJson = objectMapper.readTree(created.getResponse().getContentAsString());
        UUID noteId = UUID.fromString(createdJson.get("id").asText());
        long v0 = createdJson.get("version").asLong();

        // Manager cannot view PRIVATE note
        mockMvc.perform(get("/api/notes/" + noteId)
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isNotFound());

        // Cannot close PRIVATE note directly (PRIVATE -> CLOSED forbidden)
        mockMvc.perform(post("/api/notes/" + noteId + "/close")
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("version", v0))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("INVALID_STATE_TRANSITION"));

        // Share PRIVATE -> SHARED_WITH_MANAGER (atomically persisting content edits + stamping manager/dept)
        MvcResult shared = mockMvc.perform(post("/api/notes/" + noteId + "/share")
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Architecture notes (shared)",
                                "version", v0
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SHARED_WITH_MANAGER"))
                .andExpect(jsonPath("$.title").value("Architecture notes (shared)"))
                .andExpect(jsonPath("$.managerId").value(managerUser.getId().toString()))
                .andExpect(jsonPath("$.departmentId").value(engineering.getId().toString()))
                .andReturn();
        long v1 = objectMapper.readTree(shared.getResponse().getContentAsString()).get("version").asLong();

        // Stale version fails with 409 OPTIMISTIC_LOCK_CONFLICT
        mockMvc.perform(patch("/api/notes/" + noteId)
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Stale edit",
                                "version", v0
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("OPTIMISTIC_LOCK_CONFLICT"));

        // Shared note cannot be deleted
        mockMvc.perform(delete("/api/notes/" + noteId)
                        .header("Authorization", "Bearer " + recruitToken)
                        .param("version", String.valueOf(v1)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("DELETE_NOT_ALLOWED"));

        // Manager can view shared note; unrelated manager cannot; manager cannot close
        mockMvc.perform(get("/api/notes/" + noteId)
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/notes/" + noteId)
                        .header("Authorization", "Bearer " + otherManagerToken))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/notes/" + noteId + "/close")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("version", v1))))
                .andExpect(status().isForbidden());

        // Close SHARED_WITH_MANAGER -> CLOSED
        MvcResult closed = mockMvc.perform(post("/api/notes/" + noteId + "/close")
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("version", v1))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andReturn();
        long v2 = objectMapper.readTree(closed.getResponse().getContentAsString()).get("version").asLong();

        // Closed note is immutable
        mockMvc.perform(patch("/api/notes/" + noteId)
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Edit closed",
                                "version", v2
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("TERMINAL_STATE_IMMUTABLE"));

        // Tag length > 30 and > 20 unique tags rejected
        mockMvc.perform(post("/api/notes")
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "entryDate", "2026-12-03",
                                "title", "Long tag test",
                                "content", "Body",
                                "tags", List.of("a".repeat(31))
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_TAG"));

        List<String> tooMany = new ArrayList<>();
        for (int i = 1; i <= 21; i++) {
            tooMany.add("tag-" + i);
        }
        mockMvc.perform(post("/api/notes")
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "entryDate", "2026-12-03",
                                "title", "Too many tags test",
                                "content", "Body",
                                "tags", tooMany
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("TOO_MANY_TAGS"));

        // Private note delete works
        MvcResult deletable = mockMvc.perform(post("/api/notes")
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "entryDate", "2026-12-03",
                                "title", "Temporary scratchpad",
                                "content", "Delete me"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode deletableJson = objectMapper.readTree(deletable.getResponse().getContentAsString());
        String deletableId = deletableJson.get("id").asText();
        long dv0 = deletableJson.get("version").asLong();
        MvcResult edited = mockMvc.perform(patch("/api/notes/" + deletableId)
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "content", "Newer edit from another tab",
                                "version", dv0
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        long dv1 = objectMapper.readTree(edited.getResponse().getContentAsString()).get("version").asLong();

        // Stale delete from an older view is rejected
        mockMvc.perform(delete("/api/notes/" + deletableId)
                        .header("Authorization", "Bearer " + recruitToken)
                        .param("version", String.valueOf(dv0)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("OPTIMISTIC_LOCK_CONFLICT"));

        mockMvc.perform(delete("/api/notes/" + deletableId)
                        .header("Authorization", "Bearer " + recruitToken)
                        .param("version", String.valueOf(dv1)))
                .andExpect(status().isNoContent());
    }

    @Test
    void tagFilteringLikeEscapingPaginationAndCsvExportWork() throws Exception {
        UUID n1 = createAndMaybeShare(recruitToken, "2026-12-01", "100% SQL notes", "Body 1", List.of("sql", "backend"), true);
        createAndMaybeShare(recruitToken, "2026-12-02", "=CMD() note", "Body 2", List.of("security"), true);
        createAndMaybeShare(recruitToken, "2026-12-03", "Private journal", "Secret", List.of("sql"), false);

        // Tag filter for manager returns only shared note with tag "sql"
        mockMvc.perform(get("/api/notes")
                        .header("Authorization", "Bearer " + managerToken)
                        .param("tag", "SQL"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(n1.toString()));

        // Escaped % search matches only "100% SQL notes"
        mockMvc.perform(get("/api/notes")
                        .header("Authorization", "Bearer " + adminToken)
                        .param("q", "100%"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].title").value("100% SQL notes"));

        // Manager CSV includes Recruit column, user-friendly Shared status, neutralizes formula, hides private note
        MvcResult managerCsv = mockMvc.perform(get("/api/notes/export.csv")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"onboarding-notes.csv\""))
                .andReturn();
        String managerCsvBody = managerCsv.getResponse().getContentAsString();
        assertThat(managerCsvBody).startsWith("Date,Recruit,Title,Tags,Status,Content\r\n");
        assertThat(managerCsvBody).contains("Rohan Recruit");
        assertThat(managerCsvBody).contains(",Shared,");
        assertThat(managerCsvBody).contains("'=CMD() note");
        assertThat(managerCsvBody).doesNotContain("Private journal");

        // Recruit CSV omits Recruit column and includes private note
        MvcResult recruitCsv = mockMvc.perform(get("/api/notes/export.csv")
                        .header("Authorization", "Bearer " + recruitToken))
                .andExpect(status().isOk())
                .andReturn();
        String recruitCsvBody = recruitCsv.getResponse().getContentAsString();
        assertThat(recruitCsvBody).startsWith("Date,Title,Tags,Status,Content\r\n");
        assertThat(recruitCsvBody).contains("Private journal");
    }

    private UUID createAndMaybeShare(
            String token,
            String date,
            String title,
            String content,
            List<String> tags,
            boolean share
    ) throws Exception {
        MvcResult created = mockMvc.perform(post("/api/notes")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "entryDate", date,
                                "title", title,
                                "content", content,
                                "tags", tags
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode json = objectMapper.readTree(created.getResponse().getContentAsString());
        UUID id = UUID.fromString(json.get("id").asText());
        long version = json.get("version").asLong();
        if (share) {
            mockMvc.perform(post("/api/notes/" + id + "/share")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("version", version))))
                    .andExpect(status().isOk());
        }
        return id;
    }

    private User createUser(String name, String email, UserRole role, Department department, User manager) {
        User user = new User();
        user.setName(name);
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode("Password123!"));
        user.setRole(role);
        user.setAccountStatus(AccountStatus.ACTIVE);
        user.setDepartment(department);
        user.setManager(manager);
        user.setTokensValidAfter(Instant.now().minusSeconds(60));
        return userRepository.saveAndFlush(user);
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
