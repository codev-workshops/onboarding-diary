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
class IssueIntegrationTest {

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
    private User recruitUser;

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

        managerUser = createUser("Maya Manager", "maya.issuemgr@example.com", UserRole.MANAGER, engineering, null);
        createUser("Other Manager", "other.issuemgr@example.com", UserRole.MANAGER, engineering, null);
        recruitUser = createUser("Rohan Recruit", "rohan.issuerec@example.com", UserRole.RECRUIT, engineering, managerUser);

        adminToken = login("admin@onboardingdiary.local", "Admin123!");
        managerToken = login("maya.issuemgr@example.com", "Password123!");
        otherManagerToken = login("other.issuemgr@example.com", "Password123!");
        recruitToken = login("rohan.issuerec@example.com", "Password123!");
    }

    @Test
    void recruitIssueLifecycleRequiresResolutionNotesOnResolveAndEnforcesGuards() throws Exception {
        // Create DRAFT issue
        MvcResult createDraft = mockMvc.perform(post("/api/issues")
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "entryDate", "2026-12-03",
                                "title", "VPN token expired",
                                "description", "Cannot connect to staging VPN since morning.",
                                "severity", "HIGH",
                                "initialStatus", "DRAFT"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.managerId").isEmpty())
                .andReturn();

        JsonNode draftJson = objectMapper.readTree(createDraft.getResponse().getContentAsString());
        UUID draftId = UUID.fromString(draftJson.get("id").asText());
        long v0 = draftJson.get("version").asLong();

        // Manager cannot see DRAFT
        mockMvc.perform(get("/api/issues/" + draftId)
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isNotFound());

        // Publish DRAFT -> OPEN (stamps manager and department)
        MvcResult published = mockMvc.perform(patch("/api/issues/" + draftId)
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "status", "OPEN",
                                "version", v0
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.managerId").value(managerUser.getId().toString()))
                .andExpect(jsonPath("$.departmentId").value(engineering.getId().toString()))
                .andReturn();
        long v1 = objectMapper.readTree(published.getResponse().getContentAsString()).get("version").asLong();

        // Stale version fails with 409 OPTIMISTIC_LOCK_CONFLICT
        mockMvc.perform(patch("/api/issues/" + draftId)
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Stale update",
                                "version", v0
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("OPTIMISTIC_LOCK_CONFLICT"));

        // Non-draft cannot be deleted
        mockMvc.perform(delete("/api/issues/" + draftId)
                        .header("Authorization", "Bearer " + recruitToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("DELETE_NOT_ALLOWED"));

        // Manager can view published issue; unrelated manager cannot; manager cannot PATCH
        mockMvc.perform(get("/api/issues/" + draftId)
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/issues/" + draftId)
                        .header("Authorization", "Bearer " + otherManagerToken))
                .andExpect(status().isNotFound());
        mockMvc.perform(patch("/api/issues/" + draftId)
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("title", "No", "version", v1))))
                .andExpect(status().isForbidden());

        // Resolving without resolutionNotes fails with 400 RESOLUTION_NOTES_REQUIRED
        mockMvc.perform(patch("/api/issues/" + draftId)
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "status", "RESOLVED",
                                "version", v1
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("RESOLUTION_NOTES_REQUIRED"));

        // OPEN -> IN_PROGRESS -> RESOLVED with resolutionNotes
        MvcResult inProgress = mockMvc.perform(patch("/api/issues/" + draftId)
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "status", "IN_PROGRESS",
                                "version", v1
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andReturn();
        long v2 = objectMapper.readTree(inProgress.getResponse().getContentAsString()).get("version").asLong();

        // Reverse transition IN_PROGRESS -> OPEN fails with 409
        mockMvc.perform(patch("/api/issues/" + draftId)
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "status", "OPEN",
                                "version", v2
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("INVALID_STATE_TRANSITION"));

        // Resolve with resolutionNotes succeeds
        MvcResult resolved = mockMvc.perform(patch("/api/issues/" + draftId)
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "status", "RESOLVED",
                                "resolutionNotes", "IT reissued MFA hardware key and verified VPN access.",
                                "version", v2
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESOLVED"))
                .andExpect(jsonPath("$.resolutionNotes").value("IT reissued MFA hardware key and verified VPN access."))
                .andReturn();
        long v3 = objectMapper.readTree(resolved.getResponse().getContentAsString()).get("version").asLong();

        // Terminal RESOLVED is immutable
        mockMvc.perform(patch("/api/issues/" + draftId)
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Attempt edit after resolve",
                                "version", v3
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("TERMINAL_STATE_IMMUTABLE"));

        // Draft delete works
        MvcResult deletableDraft = mockMvc.perform(post("/api/issues")
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "entryDate", "2026-12-03",
                                "title", "Disposable draft",
                                "description", "Remove me",
                                "severity", "LOW",
                                "initialStatus", "DRAFT"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        String deletableId = objectMapper.readTree(deletableDraft.getResponse().getContentAsString()).get("id").asText();
        mockMvc.perform(delete("/api/issues/" + deletableId)
                        .header("Authorization", "Bearer " + recruitToken))
                .andExpect(status().isNoContent());
    }

    @Test
    void filteringLikeEscapingPaginationAndCsvExportWorkAcrossRoles() throws Exception {
        createIssue(recruitToken, "2026-12-01", "100% disk usage alert", "Full description 1", "CRITICAL", "OPEN");
        createIssue(recruitToken, "2026-12-02", "Laptop keyboard rattle", "Full description 2", "LOW", "OPEN");
        createIssue(recruitToken, "2026-12-03", "=SUM(1,2) formula title", "Full description 3", "MEDIUM", "OPEN");
        createIssue(recruitToken, "2026-12-03", "Private draft issue", "Hidden from manager", "HIGH", "DRAFT");

        // Escaped % search matches only "100% disk usage alert"
        mockMvc.perform(get("/api/issues")
                        .header("Authorization", "Bearer " + adminToken)
                        .param("q", "100%"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].title").value("100% disk usage alert"));

        // Multi-value severity filter + pagination
        mockMvc.perform(get("/api/issues")
                        .header("Authorization", "Bearer " + managerToken)
                        .param("severity", "CRITICAL,MEDIUM")
                        .param("size", "1")
                        .param("page", "0"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content.length()").value(1));

        // Manager CSV includes Recruit column, exports all 3 published issues ignoring pagination, neutralizes formula
        MvcResult managerCsv = mockMvc.perform(get("/api/issues/export.csv")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"onboarding-issues.csv\""))
                .andReturn();
        String managerCsvBody = managerCsv.getResponse().getContentAsString();
        assertThat(managerCsvBody).startsWith("Date,Recruit,Title,Severity,Status,Tags,Description,Resolution Notes\r\n");
        assertThat(managerCsvBody).contains("Rohan Recruit");
        assertThat(managerCsvBody).contains("'=SUM(1,2) formula title");
        assertThat(managerCsvBody).doesNotContain("Private draft issue");

        // Recruit CSV omits Recruit column and includes private draft
        MvcResult recruitCsv = mockMvc.perform(get("/api/issues/export.csv")
                        .header("Authorization", "Bearer " + recruitToken))
                .andExpect(status().isOk())
                .andReturn();
        String recruitCsvBody = recruitCsv.getResponse().getContentAsString();
        assertThat(recruitCsvBody).startsWith("Date,Title,Severity,Status,Tags,Description,Resolution Notes\r\n");
        assertThat(recruitCsvBody).contains("Private draft issue");
    }

    private void createIssue(
            String token,
            String date,
            String title,
            String description,
            String severity,
            String initialStatus
    ) throws Exception {
        mockMvc.perform(post("/api/issues")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "entryDate", date,
                                "title", title,
                                "description", description,
                                "severity", severity,
                                "initialStatus", initialStatus
                        ))))
                .andExpect(status().isCreated());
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
