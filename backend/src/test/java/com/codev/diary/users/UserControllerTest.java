package com.codev.diary.users;

import static com.codev.diary.support.AuthTestSupport.ADMIN;
import static com.codev.diary.support.AuthTestSupport.DEV_PASSWORD;
import static com.codev.diary.support.AuthTestSupport.MANAGER;
import static com.codev.diary.support.AuthTestSupport.RECRUIT;
import static com.codev.diary.support.AuthTestSupport.accessToken;
import static com.codev.diary.support.AuthTestSupport.bearer;
import static com.codev.diary.support.AuthTestSupport.json;
import static com.codev.diary.support.AuthTestSupport.login;
import static com.codev.diary.support.AuthTestSupport.read;
import static com.codev.diary.support.AuthTestSupport.uniqueEmail;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.codev.diary.auth.ResetTokenSender;
import com.codev.diary.security.Role;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;

@SpringBootTest
@AutoConfigureMockMvc
class UserControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @MockitoBean
    private ResetTokenSender resetTokenSender;

    private String adminToken;
    private String managerToken;
    private String recruitToken;
    private User adminUser;
    private User managerUser;
    private User recruitUser;
    private Set<Long> existingUserIds;

    @BeforeEach
    void setUp() throws Exception {
        clearInvocations(resetTokenSender);
        existingUserIds = userRepository.findAll().stream().map(User::getId).collect(java.util.stream.Collectors.toSet());
        adminToken = accessToken(mockMvc, ADMIN);
        managerToken = accessToken(mockMvc, MANAGER);
        recruitToken = accessToken(mockMvc, RECRUIT);
        adminUser = userRepository.findByEmailIgnoreCase(ADMIN).orElseThrow();
        managerUser = userRepository.findByEmailIgnoreCase(MANAGER).orElseThrow();
        recruitUser = userRepository.findByEmailIgnoreCase(RECRUIT).orElseThrow();
    }

    @AfterEach
    void tearDown() {
        List<User> created = userRepository.findAll().stream()
                .filter(u -> !existingUserIds.contains(u.getId()))
                .toList();
        if (!created.isEmpty()) {
            created.forEach(u -> u.setManagerId(null));
            userRepository.saveAllAndFlush(created);
            userRepository.deleteAll(created);
        }
    }

    @Test
    void listUsersEnforcesRbacAndScopingAndFilters() throws Exception {
        mockMvc.perform(get("/api/v1/users")).andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/users").header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        // Admin sees all users, never passwordHash
        String adminList = mockMvc.perform(get("/api/v1/users")
                        .param("page", "0")
                        .param("size", "20")
                        .param("sort", "email,asc")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(content().string(not(containsString("passwordHash"))))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(read(adminList).get("totalElements").asLong()).isGreaterThanOrEqualTo(3);

        // Filter by role, active, managerId, q
        mockMvc.perform(get("/api/v1/users")
                        .param("role", "RECRUIT")
                        .param("active", "true")
                        .param("managerId", managerUser.getId().toString())
                        .param("q", "riley")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].email").value(RECRUIT));

        // Blank q and wildcard q are handled safely
        mockMvc.perform(get("/api/v1/users")
                        .param("q", "   ")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/users")
                        .param("q", "%_no_such_user")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        // Manager only sees their team recruits
        String mgrList = mockMvc.perform(get("/api/v1/users")
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        JsonNode mgrItems = read(mgrList).get("items");
        assertThat(mgrItems).isNotEmpty();
        for (JsonNode item : mgrItems) {
            assertThat(item.get("managerId").asLong()).isEqualTo(managerUser.getId());
        }

        // Manager cannot escape scope using managerId filter
        mockMvc.perform(get("/api/v1/users")
                        .param("managerId", adminUser.getId().toString())
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void createUserValidatesAndReturnsCreatedProfile() throws Exception {
        // Dedicated manager keeps the shared seed manager's team unchanged for other suites.
        long teamManagerId = createUserViaApi(uniqueEmail(), Role.MANAGER, null);
        String email = uniqueEmail();
        Map<String, Object> body = Map.of(
                "email", email.toUpperCase(),
                "fullName", "Casey New",
                "role", "RECRUIT",
                "managerId", teamManagerId,
                "startDate", "2026-03-01",
                "temporaryPassword", "TempPass123");

        // Non-admins get 403
        mockMvc.perform(post("/api/v1/users")
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(body)))
                .andExpect(status().isForbidden());

        // Admin creates user
        mockMvc.perform(post("/api/v1/users")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(body)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.fullName").value("Casey New"))
                .andExpect(jsonPath("$.role").value("RECRUIT"))
                .andExpect(jsonPath("$.managerId").value(teamManagerId))
                .andExpect(jsonPath("$.managerName").value("Test MANAGER"))
                .andExpect(jsonPath("$.startDate").value("2026-03-01"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.mustChangePassword").value(true));

        // Created user can log in with temporary password
        JsonNode loggedIn = login(mockMvc, email, "TempPass123");
        assertThat(loggedIn.get("user").get("mustChangePassword").asBoolean()).isTrue();

        // Duplicate email -> 409
        mockMvc.perform(post("/api/v1/users")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(body)))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        // Weak password -> 400
        mockMvc.perform(post("/api/v1/users")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "email", uniqueEmail(),
                                "fullName", "Weak",
                                "role", "RECRUIT",
                                "temporaryPassword", "short"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("temporaryPassword"));

        // ManagerId on non-RECRUIT -> 400
        mockMvc.perform(post("/api/v1/users")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "email", uniqueEmail(),
                                "fullName", "Bad Mgr",
                                "role", "MANAGER",
                                "managerId", managerUser.getId(),
                                "temporaryPassword", "TempPass123"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("managerId"));

        // Non-manager as managerId -> 400
        mockMvc.perform(post("/api/v1/users")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "email", uniqueEmail(),
                                "fullName", "Bad Assignee",
                                "role", "RECRUIT",
                                "managerId", adminUser.getId(),
                                "temporaryPassword", "TempPass123"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("managerId"));
    }

    @Test
    void getUserEnforcesScopeAndReturns404OutOfScope() throws Exception {
        // Admin can see anyone, 404 for unknown
        mockMvc.perform(get("/api/v1/users/{id}", recruitUser.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(RECRUIT));
        mockMvc.perform(get("/api/v1/users/{id}", 999999L)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        // Manager can see self and own recruit, 404 for admin
        mockMvc.perform(get("/api/v1/users/{id}", managerUser.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/users/{id}", recruitUser.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/users/{id}", adminUser.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isNotFound());

        // Recruit can see self, 404 for manager and admin
        mockMvc.perform(get("/api/v1/users/{id}", recruitUser.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/users/{id}", managerUser.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isNotFound());
    }

    @Test
    void updateUserAndClearManagerWhenRoleChanges() throws Exception {
        long createdId = createRecruitViaApi(uniqueEmail(), managerUser.getId());
        String newEmail = uniqueEmail();

        // Non-admin -> 403
        mockMvc.perform(put("/api/v1/users/{id}", createdId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", newEmail, "fullName", "X", "role", "RECRUIT"))))
                .andExpect(status().isForbidden());

        // Duplicate email -> 409
        mockMvc.perform(put("/api/v1/users/{id}", createdId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", ADMIN, "fullName", "Dup", "role", "RECRUIT"))))
                .andExpect(status().isConflict());

        // Promote RECRUIT to MANAGER -> clears managerId
        mockMvc.perform(put("/api/v1/users/{id}", createdId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "email", newEmail,
                                "fullName", "Updated Name",
                                "role", "MANAGER",
                                "startDate", "2026-04-01"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(newEmail))
                .andExpect(jsonPath("$.fullName").value("Updated Name"))
                .andExpect(jsonPath("$.role").value("MANAGER"))
                .andExpect(jsonPath("$.managerId").doesNotExist())
                .andExpect(jsonPath("$.startDate").value("2026-04-01"));

        // Cannot demote the last active admin -> 400
        mockMvc.perform(put("/api/v1/users/{id}", adminUser.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", ADMIN, "fullName", "Ada Admin", "role", "MANAGER"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("role"));

        // Unknown user -> 404
        mockMvc.perform(put("/api/v1/users/{id}", 999999L)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", uniqueEmail(), "fullName", "Ghost", "role", "RECRUIT"))))
                .andExpect(status().isNotFound());
    }

    @Test
    void assignManagerValidatesAndUnassigns() throws Exception {
        long createdId = createRecruitViaApi(uniqueEmail(), null);

        // Non-admin -> 403
        mockMvc.perform(put("/api/v1/users/{id}/manager", createdId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("managerId", managerUser.getId()))))
                .andExpect(status().isForbidden());

        // Assign active manager
        mockMvc.perform(put("/api/v1/users/{id}/manager", createdId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("managerId", managerUser.getId()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.managerId").value(managerUser.getId()))
                .andExpect(jsonPath("$.managerName").value(managerUser.getFullName()));

        // Unassign manager (null)
        Map<String, Object> nullManager = new HashMap<>();
        nullManager.put("managerId", null);
        mockMvc.perform(put("/api/v1/users/{id}/manager", createdId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(nullManager)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.managerId").doesNotExist());

        // Assigning manager to non-RECRUIT -> 400
        mockMvc.perform(put("/api/v1/users/{id}/manager", managerUser.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("managerId", managerUser.getId()))))
                .andExpect(status().isBadRequest());

        // Assigning non-MANAGER -> 400
        mockMvc.perform(put("/api/v1/users/{id}/manager", createdId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("managerId", adminUser.getId()))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void updateStatusDeactivatesReactivatesAndPreventsSelfDeactivation() throws Exception {
        String email = uniqueEmail();
        long createdId = createRecruitViaApi(email, null);
        String userToken = login(mockMvc, email, "TempPass123").get("accessToken").asString();

        // Admin cannot deactivate self -> 400
        mockMvc.perform(put("/api/v1/users/{id}/status", adminUser.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("active", false))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("active"));

        // Deactivate target user -> 200 and existing token becomes 401
        mockMvc.perform(put("/api/v1/users/{id}/status", createdId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("active", false))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        mockMvc.perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, bearer(userToken)))
                .andExpect(status().isUnauthorized());

        // Reactivate target user -> 200 and can log in again
        mockMvc.perform(put("/api/v1/users/{id}/status", createdId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("active", true))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true));

        login(mockMvc, email, "TempPass123");

        // Deactivating a manager clears managerId on assigned recruits
        long tempMgrId = createUserViaApi(uniqueEmail(), Role.MANAGER, null);
        long assignedRecruitId = createRecruitViaApi(uniqueEmail(), tempMgrId);
        mockMvc.perform(put("/api/v1/users/{id}/status", tempMgrId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("active", false))))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/users/{id}", assignedRecruitId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.managerId").doesNotExist());
    }

    @Test
    void adminPasswordResetIssuesUsableResetToken() throws Exception {
        String email = uniqueEmail();
        long createdId = createRecruitViaApi(email, null);

        // Non-admin -> 403
        mockMvc.perform(post("/api/v1/users/{id}/password-reset", createdId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isForbidden());

        // Unknown user -> 404
        mockMvc.perform(post("/api/v1/users/{id}/password-reset", 999999L)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isNotFound());

        // Active user -> 202 and sends reset link that works with /auth/password/reset
        mockMvc.perform(post("/api/v1/users/{id}/password-reset", createdId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isAccepted())
                .andExpect(content().string(""));

        ArgumentCaptor<String> linkCaptor = ArgumentCaptor.forClass(String.class);
        verify(resetTokenSender, times(1)).send(any(User.class), linkCaptor.capture(), any());
        String link = linkCaptor.getValue();
        String token = link.substring(link.indexOf("token=") + "token=".length());

        mockMvc.perform(post("/api/v1/auth/password/reset")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("token", token, "newPassword", "ResetPass999"))))
                .andExpect(status().isNoContent());

        login(mockMvc, email, "ResetPass999");

        // Inactive user -> 400 without sending token
        clearInvocations(resetTokenSender);
        mockMvc.perform(put("/api/v1/users/{id}/status", createdId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("active", false))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/users/{id}/password-reset", createdId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isBadRequest());
        verify(resetTokenSender, never()).send(any(), any(), any());
    }

    private long createRecruitViaApi(String email, Long managerId) throws Exception {
        return createUserViaApi(email, Role.RECRUIT, managerId);
    }

    private long createUserViaApi(String email, Role role, Long managerId) throws Exception {
        Map<String, Object> payload = new HashMap<>();
        payload.put("email", email);
        payload.put("fullName", "Test " + role.name());
        payload.put("role", role.name());
        payload.put("temporaryPassword", "TempPass123");
        if (managerId != null) {
            payload.put("managerId", managerId);
        }
        String response = mockMvc.perform(post("/api/v1/users")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(payload)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return read(response).get("id").asLong();
    }
}
