package com.codev.diary.feedback;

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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;

@SpringBootTest
@AutoConfigureMockMvc
class FeedbackControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private FeedbackRepository feedbackRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private User adminUser;
    private User managerUser;
    private User recruitUser;
    private User otherManager;
    private User otherRecruit;

    private String adminToken;
    private String managerToken;
    private String recruitToken;
    private String otherManagerToken;
    private String otherRecruitToken;

    @BeforeEach
    void setUp() throws Exception {
        feedbackRepository.deleteAll();

        adminUser = userRepository.findByEmailIgnoreCase(ADMIN).orElseThrow();
        managerUser = userRepository.findByEmailIgnoreCase(MANAGER).orElseThrow();
        recruitUser = userRepository.findByEmailIgnoreCase(RECRUIT).orElseThrow();

        otherManager = createUser(uniqueEmail(), "Other Manager", Role.MANAGER, null);
        otherRecruit = createUser(uniqueEmail(), "Other Recruit", Role.RECRUIT, otherManager.getId());

        adminToken = accessToken(mockMvc, ADMIN);
        managerToken = accessToken(mockMvc, MANAGER);
        recruitToken = accessToken(mockMvc, RECRUIT);
        otherManagerToken = accessToken(mockMvc, otherManager.getEmail());
        otherRecruitToken = accessToken(mockMvc, otherRecruit.getEmail());
    }

    @Test
    void unauthenticatedRequestsReturn401ProblemJson() throws Exception {
        mockMvc.perform(get("/api/v1/feedback"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        mockMvc.perform(post("/api/v1/feedback")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("recipientId", recruitUser.getId(), "body", "Hello"))))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        mockMvc.perform(get("/api/v1/feedback/1")).andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/v1/feedback/1")).andExpect(status().isUnauthorized());
    }

    @Test
    void managerAndRecruitCanCreateFeedbackWithServerDerivedDirection() throws Exception {
        String mgrResponse = mockMvc.perform(post("/api/v1/feedback")
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "recipientId", recruitUser.getId(),
                                "body", "Great first week!",
                                "rating", 5))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.authorId").value(managerUser.getId()))
                .andExpect(jsonPath("$.authorName").value("Morgan Manager"))
                .andExpect(jsonPath("$.recipientId").value(recruitUser.getId()))
                .andExpect(jsonPath("$.recipientName").value("Riley Recruit"))
                .andExpect(jsonPath("$.direction").value("MANAGER_TO_RECRUIT"))
                .andExpect(jsonPath("$.rating").value(5))
                .andExpect(jsonPath("$.body").value("Great first week!"))
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andReturn()
                .getResponse()
                .getContentAsString();
        Long mgrFeedbackId = read(mgrResponse).get("id").asLong();

        // Rating is optional
        Map<String, Object> noRating = new HashMap<>();
        noRating.put("recipientId", managerUser.getId());
        noRating.put("body", "Thanks for the clear onboarding plan.");
        String recResponse = mockMvc.perform(post("/api/v1/feedback")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(noRating)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.direction").value("RECRUIT_TO_MANAGER"))
                .andExpect(jsonPath("$.rating").isEmpty())
                .andReturn()
                .getResponse()
                .getContentAsString();
        Long recFeedbackId = read(recResponse).get("id").asLong();

        assertThat(feedbackRepository.findById(mgrFeedbackId)).isPresent();
        assertThat(feedbackRepository.findById(recFeedbackId)).isPresent();
    }

    @Test
    void createEnforcesRoleScopeAndValidation() throws Exception {
        // Admin cannot create feedback -> 403
        mockMvc.perform(post("/api/v1/feedback")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("recipientId", recruitUser.getId(), "body", "Admin note"))))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        // Self-feedback -> 400
        mockMvc.perform(post("/api/v1/feedback")
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("recipientId", managerUser.getId(), "body", "Self praise"))))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors[0].field").value("recipientId"));

        // Invalid rating and blank body -> 400
        mockMvc.perform(post("/api/v1/feedback")
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("recipientId", recruitUser.getId(), "body", "   ", "rating", 6))))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors").isArray());

        mockMvc.perform(post("/api/v1/feedback")
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("recipientId", recruitUser.getId(), "body", "Ok", "rating", 0))))
                .andExpect(status().isBadRequest());

        // Manager -> out-of-scope recruit -> 404
        mockMvc.perform(post("/api/v1/feedback")
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("recipientId", otherRecruit.getId(), "body", "Out of scope"))))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        // Recruit -> out-of-scope manager -> 404
        mockMvc.perform(post("/api/v1/feedback")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("recipientId", otherManager.getId(), "body", "Wrong manager"))))
                .andExpect(status().isNotFound());

        // Unassigned recruit (self-signup) -> 400 for both existing and nonexistent recipient IDs
        String unassignedToken = signup(mockMvc, uniqueEmail(), DEV_PASSWORD)
                .get("accessToken")
                .asString();
        mockMvc.perform(post("/api/v1/feedback")
                        .header(HttpHeaders.AUTHORIZATION, bearer(unassignedToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("recipientId", managerUser.getId(), "body", "No manager yet"))))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        mockMvc.perform(post("/api/v1/feedback")
                        .header(HttpHeaders.AUTHORIZATION, bearer(unassignedToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("recipientId", 999999L, "body", "No manager yet"))))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void listAndGetEnforceScopingFiltersAndPagination() throws Exception {
        Feedback f1 = feedbackRepository.save(new Feedback(
                managerUser.getId(), recruitUser.getId(), FeedbackDirection.MANAGER_TO_RECRUIT, (short) 5, "Team1 M->R"));
        Feedback f2 = feedbackRepository.save(new Feedback(
                recruitUser.getId(), managerUser.getId(), FeedbackDirection.RECRUIT_TO_MANAGER, (short) 4, "Team1 R->M"));
        Feedback f3 = feedbackRepository.save(new Feedback(
                otherManager.getId(), otherRecruit.getId(), FeedbackDirection.MANAGER_TO_RECRUIT, (short) 3, "Team2 M->R"));

        // Recruit sees only f1 & f2
        mockMvc.perform(get("/api/v1/feedback")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.items.length()").value(2));

        // Manager sees f1 & f2, NOT f3
        mockMvc.perform(get("/api/v1/feedback")
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));

        // Admin sees all 3 with paging
        mockMvc.perform(get("/api/v1/feedback")
                        .param("page", "0")
                        .param("size", "2")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.items.length()").value(2));

        // Filters: direction, recipientId, authorId
        mockMvc.perform(get("/api/v1/feedback")
                        .param("direction", "RECRUIT_TO_MANAGER")
                        .param("recipientId", managerUser.getId().toString())
                        .param("authorId", recruitUser.getId().toString())
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(f2.getId()));

        // Unsupported sort field -> 400 problem+json
        mockMvc.perform(get("/api/v1/feedback")
                        .param("sort", "authorName,asc")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors[0].field").value("sort"));

        // GET /{id}: in-scope succeeds, out-of-scope returns 404
        mockMvc.perform(get("/api/v1/feedback/{id}", f1.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.body").value("Team1 M->R"));

        mockMvc.perform(get("/api/v1/feedback/{id}", f3.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        mockMvc.perform(get("/api/v1/feedback/{id}", f3.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/v1/feedback/{id}", f3.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(f3.getId()));

        // Manager of recipient can view feedback even if authored by a previous manager
        Feedback priorMgrFeedback = feedbackRepository.save(new Feedback(
                otherManager.getId(), recruitUser.getId(), FeedbackDirection.MANAGER_TO_RECRUIT, (short) 4, "Prior mgr"));
        mockMvc.perform(get("/api/v1/feedback/{id}", priorMgrFeedback.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(priorMgrFeedback.getId()));
    }

    @Test
    void deleteIsAdminOnlyAndFeedbackIsImmutable() throws Exception {
        Feedback saved = feedbackRepository.save(new Feedback(
                managerUser.getId(), recruitUser.getId(), FeedbackDirection.MANAGER_TO_RECRUIT, (short) 5, "Immutable"));

        // PUT / PATCH not supported (immutable)
        mockMvc.perform(put("/api/v1/feedback/{id}", saved.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isMethodNotAllowed());
        mockMvc.perform(patch("/api/v1/feedback/{id}", saved.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isMethodNotAllowed());

        // Manager and Recruit cannot delete -> 403
        mockMvc.perform(delete("/api/v1/feedback/{id}", saved.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/v1/feedback/{id}", saved.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isForbidden());

        // Admin deletes -> 204, then 404
        mockMvc.perform(delete("/api/v1/feedback/{id}", saved.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/feedback/{id}", saved.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/v1/feedback/{id}", saved.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isNotFound());
    }

    private User createUser(String email, String fullName, Role role, Long managerId) {
        User u = new User(email, passwordEncoder.encode(DEV_PASSWORD), fullName, role);
        u.setManagerId(managerId);
        u.setMustChangePassword(false);
        return userRepository.save(u);
    }
}
