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
import com.onboardingdiary.repository.CommentRepository;
import com.onboardingdiary.repository.DepartmentRepository;
import com.onboardingdiary.repository.TaskCategoryRepository;
import com.onboardingdiary.repository.UserRepository;
import com.onboardingdiary.security.JwtService;
import java.util.ArrayList;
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

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SearchAndTagCloudIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private CommentRepository commentRepository;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private TaskCategoryRepository taskCategoryRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtService jwtService;

    private Department engineering;
    private Department product;
    private TaskCategory training;
    private User admin;
    private User managerA;
    private User managerB;
    private User recruitA;
    private User recruitB;
    private String adminToken;
    private String managerAToken;
    private String managerBToken;
    private String recruitAToken;
    private String recruitBToken;
    private String marker;

    @BeforeEach
    void setUp() {
        engineering = departmentRepository.findByCode("ENGINEERING").orElseThrow();
        product = departmentRepository.findByCode("PRODUCT").orElseThrow();
        training = taskCategoryRepository.findByCode("TRAINING").orElseThrow();
        marker = "srch" + UUID.randomUUID().toString().substring(0, 8);
        admin = saveUser("adm-" + marker + "@search.test", "Admin", UserRole.ADMIN, null, null);
        managerA = saveUser("mgra-" + marker + "@search.test", "Manager A", UserRole.MANAGER, engineering, null);
        managerB = saveUser("mgrb-" + marker + "@search.test", "Manager B", UserRole.MANAGER, product, null);
        recruitA = saveUser("reca-" + marker + "@search.test", "Recruit A", UserRole.RECRUIT, engineering, managerA);
        recruitB = saveUser("recb-" + marker + "@search.test", "Recruit B", UserRole.RECRUIT, product, managerB);
        adminToken = jwtService.generateToken(admin);
        managerAToken = jwtService.generateToken(managerA);
        managerBToken = jwtService.generateToken(managerB);
        recruitAToken = jwtService.generateToken(recruitA);
        recruitBToken = jwtService.generateToken(recruitB);
    }

    @AfterEach
    void tearDown() {
        commentRepository.deleteAll();
    }

    @Test
    void searchEnforcesRoleAndPrivacyMatrixAcrossAllFourTypes() throws Exception {
        // Recruit A published/shared records
        String taskId = createTask(recruitAToken, "Published Task " + marker, "Desc alpha", "TODO", List.of("vpn"));
        createIssue(recruitAToken, "Published Issue " + marker, "Broken setup", "OPEN", List.of("vpn"));
        createFeedback(recruitAToken, "Submitted Feedback " + marker, "Great mentoring", "SUBMITTED");
        createNote(recruitAToken, "Shared Note " + marker, "Long note content body", "SHARED", List.of("vpn"));

        // Recruit A private/draft records
        createTask(recruitAToken, "Draft Task " + marker, "Secret draft", "DRAFT", List.of("secret"));
        createIssue(recruitAToken, "Draft Issue " + marker, "Secret draft", "DRAFT", List.of("secret"));
        createFeedback(recruitAToken, "Draft Feedback " + marker, "Secret draft", "DRAFT");
        createNote(recruitAToken, "Private Note " + marker, "Secret private", "PRIVATE", List.of("secret"));

        // Add a comment on the published task — comments must NOT be searched
        mockMvc.perform(post("/api/tasks/" + taskId + "/comments")
                        .header("Authorization", "Bearer " + recruitAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("body", "onlyincomment-" + marker))))
                .andExpect(status().isCreated());

        // Recruit B published record in another department/manager
        createTask(recruitBToken, "Other Recruit Task " + marker, "Other dept", "TODO", List.of("other"));

        // Recruit A sees all 8 of their own records (4 published + 4 draft/private) and NOT Recruit B's
        mockMvc.perform(get("/api/search").param("q", marker)
                        .header("Authorization", "Bearer " + recruitAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.counts.tasks").value(2))
                .andExpect(jsonPath("$.counts.issues").value(2))
                .andExpect(jsonPath("$.counts.feedback").value(2))
                .andExpect(jsonPath("$.counts.notes").value(2))
                .andExpect(jsonPath("$.counts.total").value(8));

        // Manager A sees only Recruit A's 4 published/shared records (no drafts/private, no Recruit B)
        mockMvc.perform(get("/api/search").param("q", marker)
                        .header("Authorization", "Bearer " + managerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.counts.tasks").value(1))
                .andExpect(jsonPath("$.counts.issues").value(1))
                .andExpect(jsonPath("$.counts.feedback").value(1))
                .andExpect(jsonPath("$.counts.notes").value(1))
                .andExpect(jsonPath("$.counts.total").value(4));

        // Manager A cannot filter by out-of-scope Recruit B
        mockMvc.perform(get("/api/search").param("q", marker).param("recruit_id", recruitB.getId().toString())
                        .header("Authorization", "Bearer " + managerAToken))
                .andExpect(status().isForbidden());

        // Admin sees all 5 published/shared records across both recruits (never drafts/private)
        mockMvc.perform(get("/api/search").param("q", marker)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.counts.tasks").value(2))
                .andExpect(jsonPath("$.counts.issues").value(1))
                .andExpect(jsonPath("$.counts.feedback").value(1))
                .andExpect(jsonPath("$.counts.notes").value(1))
                .andExpect(jsonPath("$.counts.total").value(5));

        // Admin department filter narrows to Product (Recruit B only)
        mockMvc.perform(get("/api/search").param("q", marker).param("department_id", product.getId().toString())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.counts.total").value(1))
                .andExpect(jsonPath("$.tasks.items[0].recruitId").value(recruitB.getId().toString()));

        // Comments are NOT searched
        mockMvc.perform(get("/api/search").param("q", "onlyincomment-" + marker)
                        .header("Authorization", "Bearer " + recruitAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.counts.total").value(0));
    }

    @Test
    void searchSupportsMultiWordWildcardEscapingClobFieldsTypeFilterAndValidation() throws Exception {
        // Long text / CLOB fields and special LIKE characters
        String longContent = "prefix ".repeat(500) + "literal_100%_check\\end " + marker;
        createNote(recruitAToken, "CLOB Note", longContent, "SHARED", List.of("clobtag"));
        createNote(recruitAToken, "Decoy Note", "literalX100abcXcheckZend " + marker, "SHARED", List.of("decoy"));

        // Issue with resolution notes
        String issueId = createIssue(recruitAToken, "VPN Drop", "Dropped on wake", "OPEN", List.of("net"));
        mockMvc.perform(patch("/api/issues/" + issueId)
                        .header("Authorization", "Bearer " + recruitAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "status", "RESOLVED",
                                "resolutionNotes", "Updated cert " + marker + " resolvedok",
                                "version", 1
                        ))))
                .andExpect(status().isOk());

        // Multi-word AND across title + tag/resolutionNotes (case-insensitive)
        mockMvc.perform(get("/api/search").param("q", "VPN RESOLVEDOK " + marker)
                        .header("Authorization", "Bearer " + recruitAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.counts.issues").value(1))
                .andExpect(jsonPath("$.counts.total").value(1));

        // Non-breaking space (\u00A0) splits terms cleanly across fields
        mockMvc.perform(get("/api/search").param("q", "VPN\u00A0RESOLVEDOK\u00A0" + marker)
                        .header("Authorization", "Bearer " + recruitAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.counts.issues").value(1))
                .andExpect(jsonPath("$.counts.total").value(1));

        // Wildcard escaping: 100%_check\end must match ONLY the literal note, not the decoy
        mockMvc.perform(get("/api/search").param("q", "literal_100%_check\\end " + marker)
                        .header("Authorization", "Bearer " + recruitAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.counts.notes").value(1))
                .andExpect(jsonPath("$.notes.items[0].title").value("CLOB Note"));

        // Type filter keeps counts for all types, returns items only for requested type
        mockMvc.perform(get("/api/search").param("q", marker).param("type", "ISSUE")
                        .header("Authorization", "Bearer " + recruitAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.counts.notes").value(2))
                .andExpect(jsonPath("$.counts.issues").value(1))
                .andExpect(jsonPath("$.issues.items.length()").value(1))
                .andExpect(jsonPath("$.notes.items.length()").value(0));

        // Short query returns 400 SEARCH_QUERY_TOO_SHORT
        mockMvc.perform(get("/api/search").param("q", "a")
                        .header("Authorization", "Bearer " + recruitAToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("SEARCH_QUERY_TOO_SHORT"));

        // Invalid type returns 400 INVALID_SEARCH_TYPE
        mockMvc.perform(get("/api/search").param("q", marker).param("type", "COMMENT")
                        .header("Authorization", "Bearer " + recruitAToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_SEARCH_TYPE"));

        // Tag-only search works without q and excludes Feedback
        createFeedback(recruitAToken, "Feedback " + marker, "No tags on feedback", "SUBMITTED");
        mockMvc.perform(get("/api/search").param("tags", "clobtag")
                        .header("Authorization", "Bearer " + recruitAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.counts.notes").value(1))
                .andExpect(jsonPath("$.counts.feedback").value(0));
    }

    @Test
    void tagCloudAggregatesAcrossEntitiesRespectsPrivacyAndFiltersAndCapsAt30() throws Exception {
        String commonTag = "tc-" + marker;
        String draftOnlyTag = "draft-" + marker;
        createTask(recruitAToken, "T1", "Desc", "TODO", List.of(commonTag, "z-tie-" + marker));
        createIssue(recruitAToken, "I1", "Desc", "OPEN", List.of(commonTag, "a-tie-" + marker));
        createNote(recruitAToken, "N1", "Body", "SHARED", List.of(commonTag));
        createTask(recruitAToken, "T2 Draft", "Desc", "DRAFT", List.of(commonTag, draftOnlyTag));
        createNote(recruitAToken, "N2 Private", "Body", "PRIVATE", List.of(draftOnlyTag));

        // Recruit A sees commonTag=4 (3 published + 1 draft) and draftOnlyTag=2
        mockMvc.perform(get("/api/dashboard/tags")
                        .header("Authorization", "Bearer " + recruitAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].tag").value(commonTag))
                .andExpect(jsonPath("$[0].count").value(4))
                .andExpect(jsonPath("$[1].tag").value(draftOnlyTag))
                .andExpect(jsonPath("$[1].count").value(2))
                .andExpect(jsonPath("$[2].tag").value("a-tie-" + marker))
                .andExpect(jsonPath("$[3].tag").value("z-tie-" + marker));

        // Manager A sees commonTag=3 and NEVER draftOnlyTag
        String mgrJson = mockMvc.perform(get("/api/dashboard/tags")
                        .header("Authorization", "Bearer " + managerAToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode mgrArr = objectMapper.readTree(mgrJson);
        assertThat(mgrArr.get(0).get("tag").asText()).isEqualTo(commonTag);
        assertThat(mgrArr.get(0).get("count").asLong()).isEqualTo(3L);
        List<String> mgrTags = new ArrayList<>();
        mgrArr.forEach(n -> mgrTags.add(n.get("tag").asText()));
        assertThat(mgrTags).doesNotContain(draftOnlyTag);

        // Manager A cannot query Recruit B's tags
        mockMvc.perform(get("/api/dashboard/tags").param("recruit_id", recruitB.getId().toString())
                        .header("Authorization", "Bearer " + managerAToken))
                .andExpect(status().isForbidden());

        // Cap at 30 tags: add 35 distinct tags on Recruit B's tasks
        List<String> first20 = new ArrayList<>();
        List<String> next15 = new ArrayList<>();
        for (int i = 1; i <= 20; i++) {
            first20.add(String.format("cap-%02d-%s", i, marker));
        }
        for (int i = 21; i <= 35; i++) {
            next15.add(String.format("cap-%02d-%s", i, marker));
        }
        createTask(recruitBToken, "Cap 1", "Desc", "TODO", first20);
        createTask(recruitBToken, "Cap 2", "Desc", "TODO", next15);

        mockMvc.perform(get("/api/dashboard/tags")
                        .param("recruit_id", recruitB.getId().toString())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(30));
    }

    private String createTask(String token, String title, String description, String status, List<String> tags)
            throws Exception {
        String body = mockMvc.perform(post("/api/tasks")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "entryDate", "2026-12-04",
                                "title", title,
                                "description", description,
                                "categoryId", training.getId().toString(),
                                "priority", "MEDIUM",
                                "initialStatus", status,
                                "tags", tags
                        ))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("id").asText();
    }

    private String createIssue(String token, String title, String description, String status, List<String> tags)
            throws Exception {
        String body = mockMvc.perform(post("/api/issues")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "entryDate", "2026-12-04",
                                "title", title,
                                "description", description,
                                "severity", "MEDIUM",
                                "initialStatus", status,
                                "tags", tags
                        ))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("id").asText();
    }

    private void createFeedback(String token, String subject, String details, String status) throws Exception {
        mockMvc.perform(post("/api/feedback")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "entryDate", "2026-12-04",
                                "subject", subject,
                                "details", details,
                                "type", "POSITIVE",
                                "initialStatus", status
                        ))))
                .andExpect(status().isCreated());
    }

    private void createNote(String token, String title, String content, String status, List<String> tags)
            throws Exception {
        String body = mockMvc.perform(post("/api/notes")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "entryDate", "2026-12-04",
                                "title", title,
                                "content", content,
                                "tags", tags
                        ))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        if ("SHARED".equals(status)) {
            String id = objectMapper.readTree(body).get("id").asText();
            mockMvc.perform(post("/api/notes/" + id + "/share")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("version", 1))))
                    .andExpect(status().isOk());
        }
    }

    private User saveUser(String email, String name, UserRole role, Department dept, User mgr) {
        User u = new User();
        u.setEmail(email);
        u.setPasswordHash(passwordEncoder.encode("Password123!"));
        u.setName(name);
        u.setRole(role);
        u.setAccountStatus(AccountStatus.ACTIVE);
        u.setDepartment(dept);
        u.setManager(mgr);
        return userRepository.save(u);
    }
}
