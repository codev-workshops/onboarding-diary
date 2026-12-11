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
class IssueControllerTest {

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
    void unauthenticatedRequestsReturn401ProblemDetail() throws Exception {
        mockMvc.perform(get("/api/v1/issues"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        mockMvc.perform(post("/api/v1/issues")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "VPN broken", "description", "Cannot connect"))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void recruitCreatesIssueWithDefaultAndExplicitFieldsAndAutoAssignedManager() throws Exception {
        String recruitToken = accessToken(mockMvc, RECRUIT);
        User recruit = userRepository.findByEmailIgnoreCase(RECRUIT).orElseThrow();
        User manager = userRepository.findByEmailIgnoreCase(MANAGER).orElseThrow();

        // Default priority MEDIUM, no taskId
        String body1 = mockMvc.perform(post("/api/v1/issues")
                        .header("Authorization", bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "  VPN issue  ", "description", "  Cannot connect to VPN  "))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.reporterId").value(recruit.getId()))
                .andExpect(jsonPath("$.reporterName").value("Riley Recruit"))
                .andExpect(jsonPath("$.assigneeId").value(manager.getId()))
                .andExpect(jsonPath("$.assigneeName").value("Morgan Manager"))
                .andExpect(jsonPath("$.taskId").isEmpty())
                .andExpect(jsonPath("$.title").value("VPN issue"))
                .andExpect(jsonPath("$.description").value("Cannot connect to VPN"))
                .andExpect(jsonPath("$.priority").value("MEDIUM"))
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.resolvedAt").isEmpty())
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andExpect(jsonPath("$.updatedAt").isNotEmpty())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(read(body1).get("id").asLong()).isPositive();

        // Explicit priority HIGH and taskId
        mockMvc.perform(post("/api/v1/issues")
                        .header("Authorization", bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "title", "Laptop access",
                                "description", "Missing sudo rights",
                                "priority", "HIGH",
                                "taskId", 42))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.priority").value("HIGH"))
                .andExpect(jsonPath("$.taskId").value(42));

        // Self-signed-up recruit with no manager has null assignee
        JsonNode otherSignup = signup(mockMvc, uniqueEmail(), DEV_PASSWORD);
        String otherRecruitToken = otherSignup.get("accessToken").asString();
        mockMvc.perform(post("/api/v1/issues")
                        .header("Authorization", bearer(otherRecruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "No manager yet", "description", "Waiting for assignment"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.assigneeId").isEmpty())
                .andExpect(jsonPath("$.assigneeName").isEmpty());
    }

    @Test
    void createIssueRejectsNonRecruitRolesAndInvalidPayloads() throws Exception {
        String managerToken = accessToken(mockMvc, MANAGER);
        String adminToken = accessToken(mockMvc, ADMIN);
        String recruitToken = accessToken(mockMvc, RECRUIT);
        String payload = json(Map.of("title", "Blocked", "description", "Details"));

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
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/issues")
                        .header("Authorization", bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "   ", "description", ""))))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors").isArray());
    }

    @Test
    void listAndGetEnforceParticipantScopingAndFilters() throws Exception {
        String recruitToken = accessToken(mockMvc, RECRUIT);
        String managerToken = accessToken(mockMvc, MANAGER);
        String adminToken = accessToken(mockMvc, ADMIN);
        User recruit = userRepository.findByEmailIgnoreCase(RECRUIT).orElseThrow();

        // Create second recruit (not assigned to seeded manager) and second manager
        JsonNode otherSignup = signup(mockMvc, uniqueEmail(), DEV_PASSWORD);
        String otherRecruitToken = otherSignup.get("accessToken").asString();
        long otherRecruitId = otherSignup.get("user").get("id").asLong();

        User otherManager = new User(
                uniqueEmail(), passwordEncoder.encode(DEV_PASSWORD), "Other Manager", Role.MANAGER);
        otherManager.setMustChangePassword(false);
        userRepository.saveAndFlush(otherManager);
        String otherManagerToken = accessToken(mockMvc, otherManager.getEmail());

        long r1Issue1 = createIssue(recruitToken, "Recruit 1 High", "Desc 1", "HIGH", null);
        long r1Issue2 = createIssue(recruitToken, "Recruit 1 Low", "Desc 2", "LOW", 7L);
        long r2Issue = createIssue(otherRecruitToken, "Recruit 2 Medium", "Desc 3", "MEDIUM", null);

        // Move r1Issue2 to IN_PROGRESS
        patchStatus(managerToken, r1Issue2, "IN_PROGRESS");

        // RECRUIT sees only own issues (2)
        mockMvc.perform(get("/api/v1/issues").header("Authorization", bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20));

        // RECRUIT filtering by another reporterId gets empty list
        mockMvc.perform(get("/api/v1/issues")
                        .param("reporterId", String.valueOf(otherRecruitId))
                        .header("Authorization", bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.items").isEmpty());

        // MANAGER sees only assigned recruit's issues (2), not otherRecruit's
        mockMvc.perform(get("/api/v1/issues").header("Authorization", bearer(managerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));

        // Other MANAGER with no recruits sees 0 issues
        mockMvc.perform(get("/api/v1/issues").header("Authorization", bearer(otherManagerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        // ADMIN sees all 3 issues and can filter by status, priority, reporterId
        mockMvc.perform(get("/api/v1/issues").header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3));

        mockMvc.perform(get("/api/v1/issues")
                        .param("status", "IN_PROGRESS")
                        .param("priority", "LOW")
                        .param("reporterId", String.valueOf(recruit.getId()))
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(r1Issue2));

        // GET /{id} participant access vs 404 for out-of-scope / missing
        mockMvc.perform(get("/api/v1/issues/{id}", r1Issue1).header("Authorization", bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(r1Issue1));
        mockMvc.perform(get("/api/v1/issues/{id}", r1Issue1).header("Authorization", bearer(managerToken)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/issues/{id}", r1Issue1).header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/issues/{id}", r1Issue1).header("Authorization", bearer(otherRecruitToken)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        mockMvc.perform(get("/api/v1/issues/{id}", r2Issue).header("Authorization", bearer(managerToken)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/issues/{id}", 999999L).header("Authorization", bearer(adminToken)))
                .andExpect(status().isNotFound());
    }

    @Test
    void updateIssueRulesForRecruitAdminAndManager() throws Exception {
        String recruitToken = accessToken(mockMvc, RECRUIT);
        String managerToken = accessToken(mockMvc, MANAGER);
        String adminToken = accessToken(mockMvc, ADMIN);
        String otherRecruitToken = signup(mockMvc, uniqueEmail(), DEV_PASSWORD).get("accessToken").asString();

        long issueId = createIssue(recruitToken, "Initial", "Initial desc", "LOW", 10L);

        // RECRUIT can edit own OPEN issue
        mockMvc.perform(put("/api/v1/issues/{id}", issueId)
                        .header("Authorization", bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "title", "Updated title",
                                "description", "Updated desc",
                                "priority", "HIGH",
                                "taskId", 11))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Updated title"))
                .andExpect(jsonPath("$.priority").value("HIGH"))
                .andExpect(jsonPath("$.taskId").value(11));

        // RECRUIT editing with omitted priority keeps existing priority
        mockMvc.perform(put("/api/v1/issues/{id}", issueId)
                        .header("Authorization", bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "Keep priority", "description", "Still high"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.priority").value("HIGH"))
                .andExpect(jsonPath("$.taskId").isEmpty());

        // Other RECRUIT gets 404
        mockMvc.perform(put("/api/v1/issues/{id}", issueId)
                        .header("Authorization", bearer(otherRecruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "Hack", "description", "Hack"))))
                .andExpect(status().isNotFound());

        // MANAGER gets 403
        mockMvc.perform(put("/api/v1/issues/{id}", issueId)
                        .header("Authorization", bearer(managerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "Manager edit", "description", "Not allowed"))))
                .andExpect(status().isForbidden());

        // Move to IN_PROGRESS -> RECRUIT cannot edit anymore (409), ADMIN still can (200)
        patchStatus(managerToken, issueId, "IN_PROGRESS");

        mockMvc.perform(put("/api/v1/issues/{id}", issueId)
                        .header("Authorization", bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "Late edit", "description", "Blocked"))))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        mockMvc.perform(put("/api/v1/issues/{id}", issueId)
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "Admin edit", "description", "Allowed in any status"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Admin edit"));
    }

    @Test
    void statusTransitionsEnforceG6RoleRulesAndResolvedAt() throws Exception {
        String recruitToken = accessToken(mockMvc, RECRUIT);
        String managerToken = accessToken(mockMvc, MANAGER);
        String adminToken = accessToken(mockMvc, ADMIN);
        String otherRecruitToken = signup(mockMvc, uniqueEmail(), DEV_PASSWORD).get("accessToken").asString();

        long issueId = createIssue(recruitToken, "Lifecycle", "Testing transitions", "MEDIUM", null);

        // Missing status -> 400
        mockMvc.perform(patch("/api/v1/issues/{id}/status", issueId)
                        .header("Authorization", bearer(managerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());

        // Invalid transition OPEN -> RESOLVED -> 409
        mockMvc.perform(patch("/api/v1/issues/{id}/status", issueId)
                        .header("Authorization", bearer(managerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("status", "RESOLVED"))))
                .andExpect(status().isConflict());

        // RECRUIT cannot move OPEN -> IN_PROGRESS -> 403
        mockMvc.perform(patch("/api/v1/issues/{id}/status", issueId)
                        .header("Authorization", bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("status", "IN_PROGRESS"))))
                .andExpect(status().isForbidden());

        // Out-of-scope recruit -> 404
        mockMvc.perform(patch("/api/v1/issues/{id}/status", issueId)
                        .header("Authorization", bearer(otherRecruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("status", "IN_PROGRESS"))))
                .andExpect(status().isNotFound());

        // MANAGER moves OPEN -> IN_PROGRESS
        mockMvc.perform(patch("/api/v1/issues/{id}/status", issueId)
                        .header("Authorization", bearer(managerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("status", "IN_PROGRESS"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.resolvedAt").isEmpty());

        // RECRUIT cannot move IN_PROGRESS -> RESOLVED -> 403
        mockMvc.perform(patch("/api/v1/issues/{id}/status", issueId)
                        .header("Authorization", bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("status", "RESOLVED"))))
                .andExpect(status().isForbidden());

        // MANAGER moves IN_PROGRESS -> RESOLVED (sets resolvedAt)
        mockMvc.perform(patch("/api/v1/issues/{id}/status", issueId)
                        .header("Authorization", bearer(managerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("status", "RESOLVED"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESOLVED"))
                .andExpect(jsonPath("$.resolvedAt").isNotEmpty());

        // RECRUIT reopens RESOLVED -> OPEN (clears resolvedAt)
        mockMvc.perform(patch("/api/v1/issues/{id}/status", issueId)
                        .header("Authorization", bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("status", "OPEN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.resolvedAt").isEmpty());

        // ADMIN moves OPEN -> IN_PROGRESS -> RESOLVED, then RECRUIT closes RESOLVED -> CLOSED
        patchStatus(adminToken, issueId, "IN_PROGRESS");
        patchStatus(adminToken, issueId, "RESOLVED");

        mockMvc.perform(patch("/api/v1/issues/{id}/status", issueId)
                        .header("Authorization", bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("status", "CLOSED"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.resolvedAt").isNotEmpty());

        // CLOSED -> OPEN is invalid -> 409
        mockMvc.perform(patch("/api/v1/issues/{id}/status", issueId)
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("status", "OPEN"))))
                .andExpect(status().isConflict());
    }

    @Test
    void deleteIssueIsAdminOnlyAndCascadesComments() throws Exception {
        String recruitToken = accessToken(mockMvc, RECRUIT);
        String managerToken = accessToken(mockMvc, MANAGER);
        String adminToken = accessToken(mockMvc, ADMIN);

        long issueId = createIssue(recruitToken, "Delete me", "Will be deleted", "LOW", null);
        createComment(recruitToken, issueId, "A comment");

        mockMvc.perform(delete("/api/v1/issues/{id}", issueId).header("Authorization", bearer(recruitToken)))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/v1/issues/{id}", issueId).header("Authorization", bearer(managerToken)))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/v1/issues/{id}", issueId).header("Authorization", bearer(adminToken)))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/issues/{id}", issueId).header("Authorization", bearer(adminToken)))
                .andExpect(status().isNotFound());
        assertThat(commentRepository.count()).isZero();

        mockMvc.perform(delete("/api/v1/issues/{id}", 999999L).header("Authorization", bearer(adminToken)))
                .andExpect(status().isNotFound());
    }

    @Test
    void commentsSupportParticipantAccessOrderingAuthorEditAndAuthorOrAdminDelete() throws Exception {
        String recruitToken = accessToken(mockMvc, RECRUIT);
        String managerToken = accessToken(mockMvc, MANAGER);
        String adminToken = accessToken(mockMvc, ADMIN);
        String otherRecruitToken = signup(mockMvc, uniqueEmail(), DEV_PASSWORD).get("accessToken").asString();

        long issueId = createIssue(recruitToken, "Commented issue", "Needs discussion", "MEDIUM", null);

        // Participants post comments
        long c1 = createComment(recruitToken, issueId, "First comment");
        long c2 = createComment(managerToken, issueId, "Second comment");
        long c3 = createComment(adminToken, issueId, "Third comment");

        // Out-of-scope user gets 404 on list and create
        mockMvc.perform(get("/api/v1/issues/{id}/comments", issueId)
                        .header("Authorization", bearer(otherRecruitToken)))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/issues/{id}/comments", issueId)
                        .header("Authorization", bearer(otherRecruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("body", "Sneaky"))))
                .andExpect(status().isNotFound());

        // Blank comment body -> 400
        mockMvc.perform(post("/api/v1/issues/{id}/comments", issueId)
                        .header("Authorization", bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("body", "   "))))
                .andExpect(status().isBadRequest());

        // List returns oldest first
        mockMvc.perform(get("/api/v1/issues/{id}/comments", issueId).header("Authorization", bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.items[0].id").value(c1))
                .andExpect(jsonPath("$.items[0].authorName").value("Riley Recruit"))
                .andExpect(jsonPath("$.items[1].id").value(c2))
                .andExpect(jsonPath("$.items[1].authorName").value("Morgan Manager"))
                .andExpect(jsonPath("$.items[2].id").value(c3))
                .andExpect(jsonPath("$.items[2].authorName").value("Ada Admin"));

        // Edit: author succeeds, non-author (including ADMIN) gets 403, missing comment gets 404
        mockMvc.perform(put("/api/v1/issues/{id}/comments/{cid}", issueId, c1)
                        .header("Authorization", bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("body", "  Edited first  "))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.body").value("Edited first"));

        mockMvc.perform(put("/api/v1/issues/{id}/comments/{cid}", issueId, c1)
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("body", "Admin cannot edit"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/v1/issues/{id}/comments/{cid}", issueId, 999999L)
                        .header("Authorization", bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("body", "Missing"))))
                .andExpect(status().isNotFound());

        // Delete: non-author non-admin gets 403
        mockMvc.perform(delete("/api/v1/issues/{id}/comments/{cid}", issueId, c2)
                        .header("Authorization", bearer(recruitToken)))
                .andExpect(status().isForbidden());

        // Author deletes own comment -> 204
        mockMvc.perform(delete("/api/v1/issues/{id}/comments/{cid}", issueId, c1)
                        .header("Authorization", bearer(recruitToken)))
                .andExpect(status().isNoContent());

        // ADMIN deletes manager's comment -> 204
        mockMvc.perform(delete("/api/v1/issues/{id}/comments/{cid}", issueId, c2)
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isNoContent());

        // Missing comment delete -> 404
        mockMvc.perform(delete("/api/v1/issues/{id}/comments/{cid}", issueId, c1)
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isNotFound());

        // Remaining comment count is 1
        mockMvc.perform(get("/api/v1/issues/{id}/comments", issueId).header("Authorization", bearer(managerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(c3));

        // Unsupported sort fields return 400 problem+json
        mockMvc.perform(get("/api/v1/issues")
                        .param("sort", "reporterName,asc")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        mockMvc.perform(get("/api/v1/issues/{id}/comments", issueId)
                        .param("sort", "authorName,asc")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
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
