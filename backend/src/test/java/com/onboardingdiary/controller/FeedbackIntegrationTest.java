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
class FeedbackIntegrationTest {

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

        managerUser = createUser("Maya Manager", "maya.fbmgr@example.com", UserRole.MANAGER, engineering, null);
        createUser("Other Manager", "other.fbmgr@example.com", UserRole.MANAGER, engineering, null);
        createUser("Rohan Recruit", "rohan.fbrec@example.com", UserRole.RECRUIT, engineering, managerUser);

        adminToken = login("admin@onboardingdiary.local", "Admin123!");
        managerToken = login("maya.fbmgr@example.com", "Password123!");
        otherManagerToken = login("other.fbmgr@example.com", "Password123!");
        recruitToken = login("rohan.fbrec@example.com", "Password123!");
    }

    @Test
    void recruitFeedbackLifecycleSupportsDraftSubmitCloseAndEnforcesGuards() throws Exception {
        // Create DRAFT feedback
        MvcResult createDraft = mockMvc.perform(post("/api/feedback")
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "entryDate", "2026-12-03",
                                "subject", "Great buddy program",
                                "type", "POSITIVE",
                                "details", "Pairing sessions accelerated my architecture understanding.",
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
        mockMvc.perform(get("/api/feedback/" + draftId)
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isNotFound());

        // Cannot close DRAFT directly (DRAFT -> CLOSED forbidden)
        mockMvc.perform(post("/api/feedback/" + draftId + "/close")
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("version", v0))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("INVALID_STATE_TRANSITION"));

        // Submit DRAFT -> SUBMITTED (stamps manager and department)
        MvcResult submitted = mockMvc.perform(patch("/api/feedback/" + draftId)
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "status", "SUBMITTED",
                                "version", v0
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.managerId").value(managerUser.getId().toString()))
                .andExpect(jsonPath("$.departmentId").value(engineering.getId().toString()))
                .andReturn();
        long v1 = objectMapper.readTree(submitted.getResponse().getContentAsString()).get("version").asLong();

        // Stale version fails with 409 OPTIMISTIC_LOCK_CONFLICT
        mockMvc.perform(patch("/api/feedback/" + draftId)
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "subject", "Stale update",
                                "version", v0
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("OPTIMISTIC_LOCK_CONFLICT"));

        // Submitted feedback cannot revert to DRAFT or be deleted
        mockMvc.perform(patch("/api/feedback/" + draftId)
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "status", "DRAFT",
                                "version", v1
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("INVALID_STATE_TRANSITION"));

        mockMvc.perform(delete("/api/feedback/" + draftId)
                        .header("Authorization", "Bearer " + recruitToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("DELETE_NOT_ALLOWED"));

        // Manager can view submitted feedback; unrelated manager cannot; manager cannot close
        mockMvc.perform(get("/api/feedback/" + draftId)
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/feedback/" + draftId)
                        .header("Authorization", "Bearer " + otherManagerToken))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/feedback/" + draftId + "/close")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("version", v1))))
                .andExpect(status().isForbidden());

        // Close SUBMITTED -> CLOSED via POST /close
        MvcResult closed = mockMvc.perform(post("/api/feedback/" + draftId + "/close")
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("version", v1))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andReturn();
        long v2 = objectMapper.readTree(closed.getResponse().getContentAsString()).get("version").asLong();

        // Terminal CLOSED is immutable
        mockMvc.perform(patch("/api/feedback/" + draftId)
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "subject", "Edit closed",
                                "version", v2
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("TERMINAL_STATE_IMMUTABLE"));

        // Draft delete works
        MvcResult deletableDraft = mockMvc.perform(post("/api/feedback")
                        .header("Authorization", "Bearer " + recruitToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "entryDate", "2026-12-03",
                                "subject", "Disposable draft",
                                "type", "SUGGESTION",
                                "details", "Remove me",
                                "initialStatus", "DRAFT"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        String deletableId = objectMapper.readTree(deletableDraft.getResponse().getContentAsString()).get("id").asText();
        mockMvc.perform(delete("/api/feedback/" + deletableId)
                        .header("Authorization", "Bearer " + recruitToken))
                .andExpect(status().isNoContent());
    }

    @Test
    void filteringLikeEscapingPaginationAndCsvExportWorkAcrossRoles() throws Exception {
        createFeedback(recruitToken, "2026-12-01", "100% helpful docs", "POSITIVE", "Details 1", "SUBMITTED");
        createFeedback(recruitToken, "2026-12-02", "Add video walkthroughs", "SUGGESTION", "Details 2", "SUBMITTED");
        createFeedback(recruitToken, "2026-12-03", "=HYPERLINK(\"x\") concern", "CONCERN", "Details 3", "SUBMITTED");
        createFeedback(recruitToken, "2026-12-03", "Private draft feedback", "CONCERN", "Hidden", "DRAFT");

        // Escaped % search matches only "100% helpful docs"
        mockMvc.perform(get("/api/feedback")
                        .header("Authorization", "Bearer " + adminToken)
                        .param("q", "100%"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].subject").value("100% helpful docs"));

        // Multi-value type filter + pagination
        mockMvc.perform(get("/api/feedback")
                        .header("Authorization", "Bearer " + managerToken)
                        .param("type", "POSITIVE,CONCERN")
                        .param("size", "1")
                        .param("page", "0"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content.length()").value(1));

        // Manager CSV includes Recruit column, exports all 3 submitted entries ignoring pagination, neutralizes formula
        MvcResult managerCsv = mockMvc.perform(get("/api/feedback/export.csv")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"onboarding-feedback.csv\""))
                .andReturn();
        String managerCsvBody = managerCsv.getResponse().getContentAsString();
        assertThat(managerCsvBody).startsWith("Date,Recruit,Subject,Type,Status,Details\r\n");
        assertThat(managerCsvBody).contains("Rohan Recruit");
        assertThat(managerCsvBody).contains("'=HYPERLINK(\"\"x\"\") concern");
        assertThat(managerCsvBody).doesNotContain("Private draft feedback");

        // Recruit CSV omits Recruit column and includes private draft
        MvcResult recruitCsv = mockMvc.perform(get("/api/feedback/export.csv")
                        .header("Authorization", "Bearer " + recruitToken))
                .andExpect(status().isOk())
                .andReturn();
        String recruitCsvBody = recruitCsv.getResponse().getContentAsString();
        assertThat(recruitCsvBody).startsWith("Date,Subject,Type,Status,Details\r\n");
        assertThat(recruitCsvBody).contains("Private draft feedback");
    }

    private void createFeedback(
            String token,
            String date,
            String subject,
            String type,
            String details,
            String initialStatus
    ) throws Exception {
        mockMvc.perform(post("/api/feedback")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "entryDate", date,
                                "subject", subject,
                                "type", type,
                                "details", details,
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
