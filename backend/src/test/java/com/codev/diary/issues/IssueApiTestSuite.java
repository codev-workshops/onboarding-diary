package com.codev.diary.issues;

import static com.codev.diary.support.AuthTestSupport.ADMIN;
import static com.codev.diary.support.AuthTestSupport.DEV_PASSWORD;
import static com.codev.diary.support.AuthTestSupport.MANAGER;
import static com.codev.diary.support.AuthTestSupport.RECRUIT;
import static com.codev.diary.support.AuthTestSupport.accessToken;
import static com.codev.diary.support.AuthTestSupport.bearer;
import static com.codev.diary.support.AuthTestSupport.json;
import static com.codev.diary.support.AuthTestSupport.read;
import static com.codev.diary.support.AuthTestSupport.signup;
import static com.codev.diary.support.AuthTestSupport.uniqueEmail;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.codev.diary.security.Role;
import com.codev.diary.users.User;
import com.codev.diary.users.UserRepository;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;

@SpringBootTest
@AutoConfigureMockMvc
class IssueApiTestSuite {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private IssueRepository issueRepository;

    @Autowired
    private IssueCommentRepository commentRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @AfterEach
    void tearDown() {
        commentRepository.deleteAll();
        issueRepository.deleteAll();
    }

    @Test
    @DisplayName("TC-ISS-001 Recruit raises issue with auto-assigned manager, optional taskId, and payload validation")
    void recruitCreatesIssueWithAutoAssignedManagerAndValidation() throws Exception {
        String recruitToken = accessToken(mockMvc, RECRUIT);
        User recruit = userRepository.findByEmailIgnoreCase(RECRUIT).orElseThrow();
        User manager = userRepository.findByEmailIgnoreCase(MANAGER).orElseThrow();

        // Default priority MEDIUM, no taskId, whitespace trimmed, assignee auto-set to recruit's manager
        String createdBody = mockMvc.perform(post("/api/v1/issues")
                        .header("Authorization", bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "title", "  VPN access broken  ",
                                "description", "  Cannot reach internal git server  "))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.reporterId").value(recruit.getId()))
                .andExpect(jsonPath("$.reporterName").value("Riley Recruit"))
                .andExpect(jsonPath("$.assigneeId").value(manager.getId()))
                .andExpect(jsonPath("$.assigneeName").value("Morgan Manager"))
                .andExpect(jsonPath("$.taskId").isEmpty())
                .andExpect(jsonPath("$.title").value("VPN access broken"))
                .andExpect(jsonPath("$.description").value("Cannot reach internal git server"))
                .andExpect(jsonPath("$.priority").value("MEDIUM"))
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.resolvedAt").isEmpty())
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andExpect(jsonPath("$.updatedAt").isNotEmpty())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(read(createdBody).get("id").asLong()).isPositive();

        // Explicit priority HIGH and optional taskId
        mockMvc.perform(post("/api/v1/issues")
                        .header("Authorization", bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "title", "Blocked on onboarding task",
                                "description", "Waiting for cloud account provisioning",
                                "priority", "HIGH",
                                "taskId", 101))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.priority").value("HIGH"))
                .andExpect(jsonPath("$.taskId").value(101))
                .andExpect(jsonPath("$.assigneeId").value(manager.getId()));

        // Unassigned recruit (no manager) gets null assigneeId/assigneeName
        String unassignedToken = signup(mockMvc, uniqueEmail(), DEV_PASSWORD).get("accessToken").asString();
        mockMvc.perform(post("/api/v1/issues")
                        .header("Authorization", bearer(unassignedToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "title", "No manager assigned",
                                "description", "Need team placement",
                                "priority", "LOW"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.priority").value("LOW"))
                .andExpect(jsonPath("$.assigneeId").isEmpty())
                .andExpect(jsonPath("$.assigneeName").isEmpty());

        // Validation: blank title/description and oversized title -> 400 problem+json
        mockMvc.perform(post("/api/v1/issues")
                        .header("Authorization", bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "   ", "description", ""))))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors").isArray());

        mockMvc.perform(post("/api/v1/issues")
                        .header("Authorization", bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "x".repeat(201), "description", "Valid description"))))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    @DisplayName("TC-ISS-002 Manager and admin POST /issues return 403; unauthenticated requests return 401")
    void managerAndAdminCannotCreateIssuesAndAnonymousIsRejected() throws Exception {
        String managerToken = accessToken(mockMvc, MANAGER);
        String adminToken = accessToken(mockMvc, ADMIN);
        String payload = json(Map.of("title", "Blocked", "description", "Details"));

        mockMvc.perform(get("/api/v1/issues"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        mockMvc.perform(post("/api/v1/issues")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        mockMvc.perform(post("/api/v1/issues")
                        .header("Authorization", bearer(managerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        mockMvc.perform(post("/api/v1/issues")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    @DisplayName("TC-ISS-003 Manager and admin G6 transitions manage resolvedAt across full lifecycle")
    void managerAndAdminTransitionsFollowG6AndSetResolvedAt() throws Exception {
        String recruitToken = accessToken(mockMvc, RECRUIT);
        String managerToken = accessToken(mockMvc, MANAGER);
        String adminToken = accessToken(mockMvc, ADMIN);

        long issue1 = createIssue(recruitToken, "Lifecycle manager", "Full cycle via manager", "HIGH", null);

        // Manager: OPEN -> IN_PROGRESS (resolvedAt stays null)
        mockMvc.perform(patch("/api/v1/issues/{id}/status", issue1)
                        .header("Authorization", bearer(managerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("status", "IN_PROGRESS"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.resolvedAt").isEmpty());

        // Manager: IN_PROGRESS -> RESOLVED (sets resolvedAt)
        String resolvedBody = mockMvc.perform(patch("/api/v1/issues/{id}/status", issue1)
                        .header("Authorization", bearer(managerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("status", "RESOLVED"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESOLVED"))
                .andExpect(jsonPath("$.resolvedAt").isNotEmpty())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(read(resolvedBody).get("resolvedAt").asString()).isNotBlank();

        // Manager: RESOLVED -> OPEN (clears resolvedAt)
        mockMvc.perform(patch("/api/v1/issues/{id}/status", issue1)
                        .header("Authorization", bearer(managerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("status", "OPEN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.resolvedAt").isEmpty());

        // Admin: OPEN -> IN_PROGRESS -> RESOLVED -> CLOSED (resolvedAt preserved on CLOSED)
        patchStatus(adminToken, issue1, "IN_PROGRESS");
        patchStatus(adminToken, issue1, "RESOLVED");
        mockMvc.perform(patch("/api/v1/issues/{id}/status", issue1)
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("status", "CLOSED"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.resolvedAt").isNotEmpty());

        // Manager can also close a RESOLVED issue
        long issue2 = createIssue(recruitToken, "Manager close", "Close after resolve", "MEDIUM", null);
        patchStatus(managerToken, issue2, "IN_PROGRESS");
        patchStatus(managerToken, issue2, "RESOLVED");
        mockMvc.perform(patch("/api/v1/issues/{id}/status", issue2)
                        .header("Authorization", bearer(managerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("status", "CLOSED"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.resolvedAt").isNotEmpty());
    }

    @Test
    @DisplayName("TC-ISS-004 Recruit transitions limited to RESOLVED->OPEN/CLOSED; invalid transitions return 409")
    void recruitTransitionsAndInvalidTransitionsEnforced() throws Exception {
        String recruitToken = accessToken(mockMvc, RECRUIT);
        String managerToken = accessToken(mockMvc, MANAGER);
        String adminToken = accessToken(mockMvc, ADMIN);

        long issueId = createIssue(recruitToken, "Recruit transition rules", "Testing G6 bounds", "MEDIUM", null);

        // Missing status -> 400
        mockMvc.perform(patch("/api/v1/issues/{id}/status", issueId)
                        .header("Authorization", bearer(managerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        // Invalid from OPEN: OPEN -> RESOLVED, OPEN -> CLOSED -> 409
        for (String invalid : new String[] {"RESOLVED", "CLOSED", "OPEN"}) {
            mockMvc.perform(patch("/api/v1/issues/{id}/status", issueId)
                            .header("Authorization", bearer(managerToken))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("status", invalid))))
                    .andExpect(status().isConflict())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        }

        // Recruit cannot start OPEN -> IN_PROGRESS -> 403
        mockMvc.perform(patch("/api/v1/issues/{id}/status", issueId)
                        .header("Authorization", bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("status", "IN_PROGRESS"))))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        patchStatus(managerToken, issueId, "IN_PROGRESS");

        // Invalid from IN_PROGRESS: IN_PROGRESS -> OPEN, IN_PROGRESS -> CLOSED -> 409
        for (String invalid : new String[] {"OPEN", "CLOSED"}) {
            mockMvc.perform(patch("/api/v1/issues/{id}/status", issueId)
                            .header("Authorization", bearer(adminToken))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("status", invalid))))
                    .andExpect(status().isConflict())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        }

        // Recruit cannot resolve IN_PROGRESS -> RESOLVED -> 403
        mockMvc.perform(patch("/api/v1/issues/{id}/status", issueId)
                        .header("Authorization", bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("status", "RESOLVED"))))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        patchStatus(managerToken, issueId, "RESOLVED");

        // Recruit reopens RESOLVED -> OPEN (clears resolvedAt)
        mockMvc.perform(patch("/api/v1/issues/{id}/status", issueId)
                        .header("Authorization", bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("status", "OPEN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.resolvedAt").isEmpty());

        // Move back to RESOLVED, then recruit closes RESOLVED -> CLOSED
        patchStatus(managerToken, issueId, "IN_PROGRESS");
        patchStatus(managerToken, issueId, "RESOLVED");

        mockMvc.perform(patch("/api/v1/issues/{id}/status", issueId)
                        .header("Authorization", bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("status", "CLOSED"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.resolvedAt").isNotEmpty());

        // Terminal state CLOSED rejects all further transitions -> 409
        for (String target : new String[] {"OPEN", "IN_PROGRESS", "RESOLVED"}) {
            mockMvc.perform(patch("/api/v1/issues/{id}/status", issueId)
                            .header("Authorization", bearer(adminToken))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("status", target))))
                    .andExpect(status().isConflict())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        }
    }

    @Test
    @DisplayName("TC-ISS-005 Edit rules: recruit edits while OPEN only; manager 403; admin edits any status")
    void editRulesByRoleAndStatus() throws Exception {
        String recruitToken = accessToken(mockMvc, RECRUIT);
        String managerToken = accessToken(mockMvc, MANAGER);
        String adminToken = accessToken(mockMvc, ADMIN);
        String otherRecruitToken = signup(mockMvc, uniqueEmail(), DEV_PASSWORD).get("accessToken").asString();

        long issueId = createIssue(recruitToken, "Initial title", "Initial description", "LOW", 5L);

        // Recruit edits own OPEN issue
        mockMvc.perform(put("/api/v1/issues/{id}", issueId)
                        .header("Authorization", bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "title", "  Refined title  ",
                                "description", "  Refined description  ",
                                "priority", "HIGH",
                                "taskId", 12))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Refined title"))
                .andExpect(jsonPath("$.description").value("Refined description"))
                .andExpect(jsonPath("$.priority").value("HIGH"))
                .andExpect(jsonPath("$.taskId").value(12));

        // Omitting priority keeps existing priority; omitting taskId clears it
        mockMvc.perform(put("/api/v1/issues/{id}", issueId)
                        .header("Authorization", bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "No task link", "description", "Still high priority"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.priority").value("HIGH"))
                .andExpect(jsonPath("$.taskId").isEmpty());

        // Manager cannot edit issues -> 403
        mockMvc.perform(put("/api/v1/issues/{id}", issueId)
                        .header("Authorization", bearer(managerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "Manager attempt", "description", "Forbidden"))))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        // Unrelated recruit cannot edit -> 404
        mockMvc.perform(put("/api/v1/issues/{id}", issueId)
                        .header("Authorization", bearer(otherRecruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "Out of scope", "description", "Not found"))))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        // Move to IN_PROGRESS -> recruit edit blocked (409), admin edit allowed (200)
        patchStatus(managerToken, issueId, "IN_PROGRESS");

        mockMvc.perform(put("/api/v1/issues/{id}", issueId)
                        .header("Authorization", bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "Blocked edit", "description", "Already in progress"))))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        mockMvc.perform(put("/api/v1/issues/{id}", issueId)
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "title", "Admin IN_PROGRESS edit",
                                "description", "Updated by admin",
                                "priority", "MEDIUM"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Admin IN_PROGRESS edit"))
                .andExpect(jsonPath("$.priority").value("MEDIUM"));

        // Move to RESOLVED and CLOSED -> recruit still blocked (409), admin still allowed (200)
        patchStatus(managerToken, issueId, "RESOLVED");
        mockMvc.perform(put("/api/v1/issues/{id}", issueId)
                        .header("Authorization", bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "Resolved edit", "description", "Blocked"))))
                .andExpect(status().isConflict());

        patchStatus(adminToken, issueId, "CLOSED");
        mockMvc.perform(put("/api/v1/issues/{id}", issueId)
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "Admin CLOSED edit", "description", "Allowed"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Admin CLOSED edit"));
    }

    @Test
    @DisplayName("TC-ISS-006 Delete rules: admin only returns 204 and cascades comments; recruit/manager return 403")
    void deleteRulesAreAdminOnlyAndCascadeComments() throws Exception {
        String recruitToken = accessToken(mockMvc, RECRUIT);
        String managerToken = accessToken(mockMvc, MANAGER);
        String adminToken = accessToken(mockMvc, ADMIN);

        long issueId = createIssue(recruitToken, "To be deleted", "Cleanup test", "LOW", null);
        createComment(recruitToken, issueId, "Comment 1");
        createComment(managerToken, issueId, "Comment 2");

        mockMvc.perform(delete("/api/v1/issues/{id}", issueId).header("Authorization", bearer(recruitToken)))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        mockMvc.perform(delete("/api/v1/issues/{id}", issueId).header("Authorization", bearer(managerToken)))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        mockMvc.perform(delete("/api/v1/issues/{id}", issueId).header("Authorization", bearer(adminToken)))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/issues/{id}", issueId).header("Authorization", bearer(adminToken)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        assertThat(commentRepository.count()).isZero();

        mockMvc.perform(delete("/api/v1/issues/{id}", 999999L).header("Authorization", bearer(adminToken)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    @DisplayName("TC-ISS-007 Comments create and list oldest-first with participant scoping, paging, and validation")
    void commentsCreateAndListOldestFirstWithScopingAndPaging() throws Exception {
        String recruitToken = accessToken(mockMvc, RECRUIT);
        String managerToken = accessToken(mockMvc, MANAGER);
        String adminToken = accessToken(mockMvc, ADMIN);
        String otherRecruitToken = signup(mockMvc, uniqueEmail(), DEV_PASSWORD).get("accessToken").asString();
        User otherManager = createUser(Role.MANAGER, "Unrelated Manager", null);
        String otherManagerToken = accessToken(mockMvc, otherManager.getEmail());

        long issueId = createIssue(recruitToken, "Discussion thread", "Needs back-and-forth", "MEDIUM", null);

        long c1 = createComment(recruitToken, issueId, "  First from recruit  ");
        long c2 = createComment(managerToken, issueId, "Second from manager");
        long c3 = createComment(adminToken, issueId, "Third from admin");

        // Oldest-first ordering verified with author names and trimmed body
        mockMvc.perform(get("/api/v1/issues/{id}/comments", issueId).header("Authorization", bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.items[0].id").value(c1))
                .andExpect(jsonPath("$.items[0].authorName").value("Riley Recruit"))
                .andExpect(jsonPath("$.items[0].body").value("First from recruit"))
                .andExpect(jsonPath("$.items[1].id").value(c2))
                .andExpect(jsonPath("$.items[1].authorName").value("Morgan Manager"))
                .andExpect(jsonPath("$.items[2].id").value(c3))
                .andExpect(jsonPath("$.items[2].authorName").value("Ada Admin"));

        // Paging on comments
        mockMvc.perform(get("/api/v1/issues/{id}/comments", issueId)
                        .param("page", "0")
                        .param("size", "2")
                        .header("Authorization", bearer(managerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].id").value(c1))
                .andExpect(jsonPath("$.items[1].id").value(c2));

        mockMvc.perform(get("/api/v1/issues/{id}/comments", issueId)
                        .param("page", "1")
                        .param("size", "2")
                        .header("Authorization", bearer(managerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(c3));

        // Validation: blank body, oversized body (>2000), and unsupported sort field -> 400
        mockMvc.perform(post("/api/v1/issues/{id}/comments", issueId)
                        .header("Authorization", bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("body", "   "))))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        mockMvc.perform(post("/api/v1/issues/{id}/comments", issueId)
                        .header("Authorization", bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("body", "a".repeat(2001)))))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        mockMvc.perform(get("/api/v1/issues/{id}/comments", issueId)
                        .param("sort", "authorName,asc")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        // Out-of-scope recruit and manager receive 404 on list and create
        for (String outOfScopeToken : new String[] {otherRecruitToken, otherManagerToken}) {
            mockMvc.perform(get("/api/v1/issues/{id}/comments", issueId)
                            .header("Authorization", bearer(outOfScopeToken)))
                    .andExpect(status().isNotFound())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
            mockMvc.perform(post("/api/v1/issues/{id}/comments", issueId)
                            .header("Authorization", bearer(outOfScopeToken))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("body", "Unauthorized comment"))))
                    .andExpect(status().isNotFound())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        }
    }

    @Test
    @DisplayName("TC-ISS-008 Comment edit is author-only; comment delete is author-or-admin")
    void commentEditIsAuthorOnlyAndDeleteIsAuthorOrAdmin() throws Exception {
        String recruitToken = accessToken(mockMvc, RECRUIT);
        String managerToken = accessToken(mockMvc, MANAGER);
        String adminToken = accessToken(mockMvc, ADMIN);

        long issueId = createIssue(recruitToken, "Comment ownership", "Test edit/delete rules", "MEDIUM", null);
        long otherIssueId = createIssue(recruitToken, "Other issue", "Cross-issue comment check", "LOW", null);

        long recruitCommentId = createComment(recruitToken, issueId, "Recruit note");
        long managerCommentId = createComment(managerToken, issueId, "Manager reply");
        long adminCommentId = createComment(adminToken, issueId, "Admin note");

        // Author edits own comment -> 200
        mockMvc.perform(put("/api/v1/issues/{id}/comments/{cid}", issueId, recruitCommentId)
                        .header("Authorization", bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("body", "  Recruit updated note  "))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.body").value("Recruit updated note"));

        // Non-authors (manager and even admin) cannot edit someone else's comment -> 403
        mockMvc.perform(put("/api/v1/issues/{id}/comments/{cid}", issueId, recruitCommentId)
                        .header("Authorization", bearer(managerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("body", "Manager hijack"))))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        mockMvc.perform(put("/api/v1/issues/{id}/comments/{cid}", issueId, recruitCommentId)
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("body", "Admin cannot edit other's comment"))))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        // Cross-issue comment ID or non-existent comment ID -> 404
        mockMvc.perform(put("/api/v1/issues/{id}/comments/{cid}", otherIssueId, recruitCommentId)
                        .header("Authorization", bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("body", "Wrong issue"))))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/v1/issues/{id}/comments/{cid}", otherIssueId, recruitCommentId)
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isNotFound());

        // Non-author non-admin cannot delete another's comment -> 403
        mockMvc.perform(delete("/api/v1/issues/{id}/comments/{cid}", issueId, managerCommentId)
                        .header("Authorization", bearer(recruitToken)))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        mockMvc.perform(delete("/api/v1/issues/{id}/comments/{cid}", issueId, recruitCommentId)
                        .header("Authorization", bearer(managerToken)))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        // Author deletes own comment -> 204
        mockMvc.perform(delete("/api/v1/issues/{id}/comments/{cid}", issueId, recruitCommentId)
                        .header("Authorization", bearer(recruitToken)))
                .andExpect(status().isNoContent());

        // Admin deletes manager's comment -> 204
        mockMvc.perform(delete("/api/v1/issues/{id}/comments/{cid}", issueId, managerCommentId)
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isNoContent());

        // Deleting already-deleted comment -> 404
        mockMvc.perform(delete("/api/v1/issues/{id}/comments/{cid}", issueId, managerCommentId)
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isNotFound());

        // Only adminCommentId remains
        mockMvc.perform(get("/api/v1/issues/{id}/comments", issueId).header("Authorization", bearer(managerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(adminCommentId));
    }

    @Test
    @DisplayName("TC-ISS-009 Issue listing filters by status, priority, reporterId with paging and sort validation")
    void issueListFiltersPagingAndSortValidation() throws Exception {
        String recruitToken = accessToken(mockMvc, RECRUIT);
        String managerToken = accessToken(mockMvc, MANAGER);
        String adminToken = accessToken(mockMvc, ADMIN);
        User recruit = userRepository.findByEmailIgnoreCase(RECRUIT).orElseThrow();

        JsonNode otherSignup = signup(mockMvc, uniqueEmail(), DEV_PASSWORD);
        String otherRecruitToken = otherSignup.get("accessToken").asString();
        long otherRecruitId = otherSignup.get("user").get("id").asLong();

        long i1 = createIssue(recruitToken, "Issue 1", "Open High", "HIGH", null);
        long i2 = createIssue(recruitToken, "Issue 2", "InProgress Low", "LOW", null);
        long i3 = createIssue(recruitToken, "Issue 3", "Resolved Medium", "MEDIUM", null);
        long i4 = createIssue(otherRecruitToken, "Issue 4", "Other Open High", "HIGH", null);

        patchStatus(managerToken, i2, "IN_PROGRESS");
        patchStatus(managerToken, i3, "IN_PROGRESS");
        patchStatus(managerToken, i3, "RESOLVED");

        // Filter by status=OPEN -> i1, i4
        mockMvc.perform(get("/api/v1/issues")
                        .param("status", "OPEN")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));

        // Filter by priority=HIGH -> i1, i4
        mockMvc.perform(get("/api/v1/issues")
                        .param("priority", "HIGH")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));

        // Filter by reporterId -> otherRecruitId (1 issue: i4)
        mockMvc.perform(get("/api/v1/issues")
                        .param("reporterId", String.valueOf(otherRecruitId))
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(i4));

        // Combined filter: status=IN_PROGRESS & priority=LOW & reporterId=recruit -> i2
        mockMvc.perform(get("/api/v1/issues")
                        .param("status", "IN_PROGRESS")
                        .param("priority", "LOW")
                        .param("reporterId", String.valueOf(recruit.getId()))
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(i2));

        // Paging + explicit valid sort (id,asc): 4 total items across 2 pages of size 2
        mockMvc.perform(get("/api/v1/issues")
                        .param("page", "0")
                        .param("size", "2")
                        .param("sort", "id,asc")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalElements").value(4))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].id").value(i1))
                .andExpect(jsonPath("$.items[1].id").value(i2));

        mockMvc.perform(get("/api/v1/issues")
                        .param("page", "1")
                        .param("size", "2")
                        .param("sort", "id,asc")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].id").value(i3))
                .andExpect(jsonPath("$.items[1].id").value(i4));

        // Unsupported sort field -> 400 problem+json
        mockMvc.perform(get("/api/v1/issues")
                        .param("sort", "reporterName,asc")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    @DisplayName("TC-ISS-010 Participant scoping isolates lists and returns 404 to unrelated recruits and managers")
    void participantScopingIsolatesListsAndReturns404ToOutOfScopeUsers() throws Exception {
        String recruit1Token = accessToken(mockMvc, RECRUIT);
        String manager1Token = accessToken(mockMvc, MANAGER);
        String adminToken = accessToken(mockMvc, ADMIN);

        JsonNode recruit2Signup = signup(mockMvc, uniqueEmail(), DEV_PASSWORD);
        String recruit2Token = recruit2Signup.get("accessToken").asString();
        long recruit2Id = recruit2Signup.get("user").get("id").asLong();

        User manager2 = createUser(Role.MANAGER, "Second Manager", null);
        String manager2Token = accessToken(mockMvc, manager2.getEmail());
        User recruit3 = createUser(Role.RECRUIT, "Third Recruit", manager2.getId());
        String recruit3Token = accessToken(mockMvc, recruit3.getEmail());

        long r1Issue = createIssue(recruit1Token, "R1 issue", "Owned by recruit 1", "HIGH", null);
        long r2Issue = createIssue(recruit2Token, "R2 issue", "Owned by unassigned recruit 2", "MEDIUM", null);
        long r3Issue = createIssue(recruit3Token, "R3 issue", "Owned by recruit 3 under manager 2", "LOW", null);

        // Recruit 1 sees only own issue; filtering by recruit2Id yields 0
        mockMvc.perform(get("/api/v1/issues").header("Authorization", bearer(recruit1Token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(r1Issue));

        mockMvc.perform(get("/api/v1/issues")
                        .param("reporterId", String.valueOf(recruit2Id))
                        .header("Authorization", bearer(recruit1Token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        // Manager 1 sees only Recruit 1's issue; Manager 2 sees only Recruit 3's issue; Admin sees all 3
        mockMvc.perform(get("/api/v1/issues").header("Authorization", bearer(manager1Token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(r1Issue));

        mockMvc.perform(get("/api/v1/issues").header("Authorization", bearer(manager2Token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(r3Issue));

        mockMvc.perform(get("/api/v1/issues").header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3));

        // Direct GET and status PATCH by unrelated recruit or unrelated manager -> 404
        mockMvc.perform(get("/api/v1/issues/{id}", r1Issue).header("Authorization", bearer(recruit2Token)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        mockMvc.perform(get("/api/v1/issues/{id}", r1Issue).header("Authorization", bearer(manager2Token)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        mockMvc.perform(get("/api/v1/issues/{id}", r2Issue).header("Authorization", bearer(manager1Token)))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/v1/issues/{id}", r3Issue).header("Authorization", bearer(manager1Token)))
                .andExpect(status().isNotFound());

        mockMvc.perform(patch("/api/v1/issues/{id}/status", r1Issue)
                        .header("Authorization", bearer(manager2Token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("status", "IN_PROGRESS"))))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        mockMvc.perform(patch("/api/v1/issues/{id}/status", r1Issue)
                        .header("Authorization", bearer(recruit2Token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("status", "IN_PROGRESS"))))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        // Assigned manager (manager2) CAN access recruit3's issue
        mockMvc.perform(get("/api/v1/issues/{id}", r3Issue).header("Authorization", bearer(manager2Token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(r3Issue))
                .andExpect(jsonPath("$.assigneeId").value(manager2.getId()));
    }

    private User createUser(Role role, String fullName, Long managerId) {
        User user = new User(uniqueEmail(), passwordEncoder.encode(DEV_PASSWORD), fullName, role);
        user.setManagerId(managerId);
        user.setMustChangePassword(false);
        return userRepository.saveAndFlush(user);
    }

    private long createIssue(String token, String title, String description, String priority, Long taskId)
            throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("title", title);
        body.put("description", description);
        if (priority != null) {
            body.put("priority", priority);
        }
        if (taskId != null) {
            body.put("taskId", taskId);
        }
        String response = mockMvc.perform(post("/api/v1/issues")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(body)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return read(response).get("id").asLong();
    }

    private void patchStatus(String token, long issueId, String newStatus) throws Exception {
        mockMvc.perform(patch("/api/v1/issues/{id}/status", issueId)
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("status", newStatus))))
                .andExpect(status().isOk());
    }

    private long createComment(String token, long issueId, String body) throws Exception {
        String response = mockMvc.perform(post("/api/v1/issues/{id}/comments", issueId)
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("body", body))))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return read(response).get("id").asLong();
    }
}
