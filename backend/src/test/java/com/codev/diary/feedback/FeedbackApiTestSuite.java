package com.codev.diary.feedback;

import static com.codev.diary.support.AuthTestSupport.ADMIN;
import static com.codev.diary.support.AuthTestSupport.DEV_PASSWORD;
import static com.codev.diary.support.AuthTestSupport.accessToken;
import static com.codev.diary.support.AuthTestSupport.bearer;
import static com.codev.diary.support.AuthTestSupport.json;
import static com.codev.diary.support.AuthTestSupport.read;
import static com.codev.diary.support.AuthTestSupport.signup;
import static com.codev.diary.support.AuthTestSupport.uniqueEmail;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.is;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * API-level tests for {@code /api/v1/feedback} covering TC-FB-001..TC-FB-006 of {@code docs/test-plan.md}: real
 * JWTs from the auth endpoints, the full security chain via MockMvc, and the Flyway-migrated H2 schema.
 */
@SpringBootTest
@AutoConfigureMockMvc
@DisplayName("Feedback API (TC-FB)")
class FeedbackApiTestSuite {

    private static final String FEEDBACK = "/api/v1/feedback";
    private static final String FEEDBACK_BY_ID = "/api/v1/feedback/{id}";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private FeedbackRepository feedbackRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private User admin;
    private User manager;
    private User recruit;
    private User peerRecruit;
    private User otherManager;
    private User otherRecruit;

    private String adminToken;
    private String managerToken;
    private String recruitToken;
    private String peerRecruitToken;
    private String otherManagerToken;
    private String otherRecruitToken;

    @BeforeEach
    void setUp() throws Exception {
        feedbackRepository.deleteAll();

        admin = userRepository.findByEmailIgnoreCase(ADMIN).orElseThrow();
        // Dedicated teams keep the shared dev seed team (used by other suites) untouched.
        manager = createUser("Mona Mentor", Role.MANAGER, null);
        recruit = createUser("Riley Rookie", Role.RECRUIT, manager.getId());
        peerRecruit = createUser("Pat Peer", Role.RECRUIT, manager.getId());
        otherManager = createUser("Olive Other", Role.MANAGER, null);
        otherRecruit = createUser("Owen Outsider", Role.RECRUIT, otherManager.getId());

        adminToken = accessToken(mockMvc, ADMIN);
        managerToken = accessToken(mockMvc, manager.getEmail());
        recruitToken = accessToken(mockMvc, recruit.getEmail());
        peerRecruitToken = accessToken(mockMvc, peerRecruit.getEmail());
        otherManagerToken = accessToken(mockMvc, otherManager.getEmail());
        otherRecruitToken = accessToken(mockMvc, otherRecruit.getEmail());
    }

    @AfterEach
    void tearDown() {
        feedbackRepository.deleteAll();
    }

    // ---------------------------------------------------------------- TC-FB-001 direction derived from role

    @Test
    @DisplayName("TC-FB-001 manager -> own team recruit creates MANAGER_TO_RECRUIT feedback (201)")
    void managerToOwnRecruitDerivesManagerToRecruit() throws Exception {
        long id = idOf(createFeedback(managerToken, body(recruit.getId(), "Great first week!", 5))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.authorId").value(manager.getId()))
                .andExpect(jsonPath("$.authorName").value("Mona Mentor"))
                .andExpect(jsonPath("$.recipientId").value(recruit.getId()))
                .andExpect(jsonPath("$.recipientName").value("Riley Rookie"))
                .andExpect(jsonPath("$.direction").value("MANAGER_TO_RECRUIT"))
                .andExpect(jsonPath("$.rating").value(5))
                .andExpect(jsonPath("$.body").value("Great first week!"))
                .andExpect(jsonPath("$.createdAt").isNotEmpty()));

        Feedback stored = feedbackRepository.findById(id).orElseThrow();
        assertThat(stored.getDirection()).isEqualTo(FeedbackDirection.MANAGER_TO_RECRUIT);
        assertThat(stored.getAuthorId()).isEqualTo(manager.getId());
        assertThat(stored.getRecipientId()).isEqualTo(recruit.getId());
        assertThat(stored.getCreatedAt()).isNotNull();
    }

    @Test
    @DisplayName("TC-FB-001 recruit -> own manager creates RECRUIT_TO_MANAGER feedback (201)")
    void recruitToOwnManagerDerivesRecruitToManager() throws Exception {
        long id = idOf(createFeedback(recruitToken, body(manager.getId(), "Thanks for the clear plan.", 4))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.authorId").value(recruit.getId()))
                .andExpect(jsonPath("$.authorName").value("Riley Rookie"))
                .andExpect(jsonPath("$.recipientId").value(manager.getId()))
                .andExpect(jsonPath("$.recipientName").value("Mona Mentor"))
                .andExpect(jsonPath("$.direction").value("RECRUIT_TO_MANAGER"))
                .andExpect(jsonPath("$.rating").value(4)));

        assertThat(feedbackRepository.findById(id).orElseThrow().getDirection())
                .isEqualTo(FeedbackDirection.RECRUIT_TO_MANAGER);
    }

    @Test
    @DisplayName("TC-FB-001 client-supplied direction/author are ignored; server derives them and trims the body")
    void clientSuppliedDirectionIsIgnored() throws Exception {
        Map<String, Object> payload = body(recruit.getId(), "   Keep it up   ", null);
        payload.put("direction", "RECRUIT_TO_MANAGER");
        payload.put("authorId", recruit.getId());

        createFeedback(managerToken, payload)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.direction").value("MANAGER_TO_RECRUIT"))
                .andExpect(jsonPath("$.authorId").value(manager.getId()))
                .andExpect(jsonPath("$.body").value("Keep it up"));
    }

    @Test
    @DisplayName("TC-FB-001 a manager can give feedback to every recruit on their team")
    void managerCanGiveFeedbackToEachTeamRecruit() throws Exception {
        createFeedback(managerToken, body(recruit.getId(), "For Riley", null)).andExpect(status().isCreated());
        createFeedback(managerToken, body(peerRecruit.getId(), "For Pat", null))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.recipientName").value("Pat Peer"))
                .andExpect(jsonPath("$.direction").value("MANAGER_TO_RECRUIT"));

        assertThat(feedbackRepository.count()).isEqualTo(2);
    }

    // ---------------------------------------------------------------- TC-FB-002 recipient scope / role checks

    @Test
    @DisplayName("TC-FB-002 manager -> recruit of another team is rejected with 404 problem+json")
    void managerToOtherTeamRecruitIs404() throws Exception {
        expectProblem(createFeedback(managerToken, body(otherRecruit.getId(), "Out of scope", null)), 404);
        assertThat(feedbackRepository.count()).isZero();
    }

    @Test
    @DisplayName("TC-FB-002 manager -> another manager or an admin is rejected with 404")
    void managerToNonRecruitIs404() throws Exception {
        expectProblem(createFeedback(managerToken, body(otherManager.getId(), "Peer manager", null)), 404);
        expectProblem(createFeedback(managerToken, body(admin.getId(), "Admin", null)), 404);
        assertThat(feedbackRepository.count()).isZero();
    }

    @Test
    @DisplayName("TC-FB-002 recruit -> a manager who is not theirs is rejected with 404")
    void recruitToOtherManagerIs404() throws Exception {
        expectProblem(createFeedback(recruitToken, body(otherManager.getId(), "Wrong manager", null)), 404);
        expectProblem(createFeedback(otherRecruitToken, body(manager.getId(), "Wrong manager", null)), 404);
        assertThat(feedbackRepository.count()).isZero();
    }

    @Test
    @DisplayName("TC-FB-002 recruit -> another recruit (even a teammate) is rejected with 404")
    void recruitToRecruitIs404() throws Exception {
        expectProblem(createFeedback(recruitToken, body(peerRecruit.getId(), "Teammate", null)), 404);
        expectProblem(createFeedback(peerRecruitToken, body(otherRecruit.getId(), "Stranger", null)), 404);
        assertThat(feedbackRepository.count()).isZero();
    }

    @Test
    @DisplayName("TC-FB-002 unknown recipient id is rejected with 404")
    void unknownRecipientIs404() throws Exception {
        expectProblem(createFeedback(managerToken, body(999_999L, "Ghost", null)), 404);
        expectProblem(createFeedback(recruitToken, body(999_999L, "Ghost", null)), 404);
    }

    @Test
    @DisplayName("TC-FB-002 self-feedback by manager or recruit is rejected with 400 on recipientId")
    void selfFeedbackIs400() throws Exception {
        expectProblem(createFeedback(managerToken, body(manager.getId(), "Self praise", 5)), 400)
                .andExpect(jsonPath("$.errors[0].field").value("recipientId"));
        expectProblem(createFeedback(recruitToken, body(recruit.getId(), "Self praise", 5)), 400)
                .andExpect(jsonPath("$.errors[0].field").value("recipientId"));
        assertThat(feedbackRepository.count()).isZero();
    }

    @Test
    @DisplayName("TC-FB-002 recruit without an assigned manager cannot create feedback (400)")
    void unassignedRecruitIs400() throws Exception {
        String unassignedToken =
                signup(mockMvc, uniqueEmail(), DEV_PASSWORD).get("accessToken").asString();
        expectProblem(createFeedback(unassignedToken, body(manager.getId(), "No manager yet", null)), 400)
                .andExpect(jsonPath("$.errors[0].field").value("recipientId"));
        assertThat(feedbackRepository.count()).isZero();
    }

    @Test
    @DisplayName("TC-FB-002 admin POST is forbidden (403 problem+json)")
    void adminCreateIs403() throws Exception {
        expectProblem(createFeedback(adminToken, body(recruit.getId(), "Admin note", 3)), 403);
        expectProblem(createFeedback(adminToken, body(manager.getId(), "Admin note", null)), 403);
        assertThat(feedbackRepository.count()).isZero();
    }

    @Test
    @DisplayName("TC-FB-002 every feedback endpoint requires a token (401 problem+json)")
    void unauthenticatedIs401() throws Exception {
        expectProblem(mockMvc.perform(get(FEEDBACK)), 401);
        expectProblem(
                mockMvc.perform(post(FEEDBACK)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(body(recruit.getId(), "Hi", null)))),
                401);
        expectProblem(mockMvc.perform(get(FEEDBACK_BY_ID, 1)), 401);
        expectProblem(mockMvc.perform(delete(FEEDBACK_BY_ID, 1)), 401);
        expectProblem(
                mockMvc.perform(get(FEEDBACK).header(HttpHeaders.AUTHORIZATION, bearer("not-a-jwt"))), 401);
    }

    // ---------------------------------------------------------------- TC-FB-003 rating 1..5 + payload validation

    @Test
    @DisplayName("TC-FB-003 rating is optional and accepts the bounds 1 and 5")
    void ratingOptionalAndBoundsAccepted() throws Exception {
        createFeedback(managerToken, body(recruit.getId(), "Lowest", 1))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.rating").value(1));
        createFeedback(managerToken, body(recruit.getId(), "Highest", 5))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.rating").value(5));
        long id = idOf(createFeedback(recruitToken, body(manager.getId(), "No rating", null))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.rating").isEmpty()));

        assertThat(feedbackRepository.findById(id).orElseThrow().getRating()).isNull();
    }

    @Test
    @DisplayName("TC-FB-003 rating 0 is rejected with 400 problem+json on field rating")
    void ratingZeroIs400() throws Exception {
        expectProblem(createFeedback(managerToken, body(recruit.getId(), "Too low", 0)), 400)
                .andExpect(jsonPath("$.errors[0].field").value("rating"));
        assertThat(feedbackRepository.count()).isZero();
    }

    @Test
    @DisplayName("TC-FB-003 rating 6 is rejected with 400 problem+json on field rating")
    void ratingSixIs400() throws Exception {
        expectProblem(createFeedback(recruitToken, body(manager.getId(), "Too high", 6)), 400)
                .andExpect(jsonPath("$.errors[0].field").value("rating"));
        assertThat(feedbackRepository.count()).isZero();
    }

    @Test
    @DisplayName("TC-FB-003 blank, missing or over-long body and missing recipientId are rejected with 400")
    void invalidPayloadIs400() throws Exception {
        expectProblem(createFeedback(managerToken, body(recruit.getId(), "   ", null)), 400)
                .andExpect(jsonPath("$.errors[0].field").value("body"));

        Map<String, Object> noBody = new HashMap<>();
        noBody.put("recipientId", recruit.getId());
        expectProblem(createFeedback(managerToken, noBody), 400)
                .andExpect(jsonPath("$.errors[0].field").value("body"));

        expectProblem(createFeedback(managerToken, body(recruit.getId(), "x".repeat(4001), null)), 400)
                .andExpect(jsonPath("$.errors[0].field").value("body"));

        expectProblem(createFeedback(managerToken, body(null, "No recipient", null)), 400)
                .andExpect(jsonPath("$.errors[0].field").value("recipientId"));

        expectProblem(
                mockMvc.perform(post(FEEDBACK)
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{not json")),
                400);

        assertThat(feedbackRepository.count()).isZero();
    }

    @Test
    @DisplayName("TC-FB-003 body of exactly 4000 characters is accepted")
    void maxLengthBodyAccepted() throws Exception {
        createFeedback(managerToken, body(recruit.getId(), "y".repeat(4000), 3))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.body").value("y".repeat(4000)));
    }

    // ---------------------------------------------------------------- TC-FB-004 immutability

    @Test
    @DisplayName("TC-FB-004 PUT and PATCH on a feedback entry return 405 for every role")
    void updateIsNotAllowed() throws Exception {
        Feedback saved = seed(manager, recruit, FeedbackDirection.MANAGER_TO_RECRUIT, 5, "Immutable");
        String change = json(Map.of("body", "Edited", "rating", 1));

        for (String token : new String[] {adminToken, managerToken, recruitToken}) {
            expectProblem(mockMvc.perform(authorized(put(FEEDBACK_BY_ID, saved.getId()), token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(change)), 405);
            expectProblem(mockMvc.perform(authorized(patch(FEEDBACK_BY_ID, saved.getId()), token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(change)), 405);
        }

        mockMvc.perform(authorized(get(FEEDBACK_BY_ID, saved.getId()), managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.body").value("Immutable"))
                .andExpect(jsonPath("$.rating").value(5));
    }

    @Test
    @DisplayName("TC-FB-004 PUT/PATCH/DELETE on the collection return 405")
    void collectionMutationIsNotAllowed() throws Exception {
        expectProblem(mockMvc.perform(authorized(put(FEEDBACK), adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[]")), 405);
        expectProblem(mockMvc.perform(authorized(patch(FEEDBACK), adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")), 405);
        expectProblem(mockMvc.perform(authorized(delete(FEEDBACK), adminToken)), 405);
    }

    // ---------------------------------------------------------------- TC-FB-005 admin delete moderation

    @Test
    @DisplayName("TC-FB-005 admin deletes feedback (204); it is then gone (404)")
    void adminDeleteIs204() throws Exception {
        Feedback saved = seed(recruit, manager, FeedbackDirection.RECRUIT_TO_MANAGER, 2, "Moderate me");

        mockMvc.perform(authorized(delete(FEEDBACK_BY_ID, saved.getId()), adminToken))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        assertThat(feedbackRepository.findById(saved.getId())).isEmpty();
        expectProblem(mockMvc.perform(authorized(get(FEEDBACK_BY_ID, saved.getId()), adminToken)), 404);
        expectProblem(mockMvc.perform(authorized(get(FEEDBACK_BY_ID, saved.getId()), recruitToken)), 404);
        mockMvc.perform(authorized(get(FEEDBACK), managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    @DisplayName("TC-FB-005 manager and recruit cannot delete, even their own feedback (403)")
    void managerAndRecruitDeleteIs403() throws Exception {
        Feedback byManager = seed(manager, recruit, FeedbackDirection.MANAGER_TO_RECRUIT, 5, "By manager");
        Feedback byRecruit = seed(recruit, manager, FeedbackDirection.RECRUIT_TO_MANAGER, 4, "By recruit");

        expectProblem(mockMvc.perform(authorized(delete(FEEDBACK_BY_ID, byManager.getId()), managerToken)), 403);
        expectProblem(mockMvc.perform(authorized(delete(FEEDBACK_BY_ID, byManager.getId()), recruitToken)), 403);
        expectProblem(mockMvc.perform(authorized(delete(FEEDBACK_BY_ID, byRecruit.getId()), recruitToken)), 403);
        expectProblem(mockMvc.perform(authorized(delete(FEEDBACK_BY_ID, byRecruit.getId()), managerToken)), 403);

        assertThat(feedbackRepository.count()).isEqualTo(2);
    }

    @Test
    @DisplayName("TC-FB-005 admin delete of an unknown id returns 404 problem+json")
    void adminDeleteUnknownIs404() throws Exception {
        expectProblem(mockMvc.perform(authorized(delete(FEEDBACK_BY_ID, 999_999L), adminToken)), 404);
    }

    // ---------------------------------------------------------------- TC-FB-006 list filters + scoping

    @Test
    @DisplayName("TC-FB-006 list is scoped: recruit sees own, manager sees team, admin sees all")
    void listIsScopedPerRole() throws Exception {
        Feedback mToR = seed(manager, recruit, FeedbackDirection.MANAGER_TO_RECRUIT, 5, "M->Riley");
        Feedback rToM = seed(recruit, manager, FeedbackDirection.RECRUIT_TO_MANAGER, 4, "Riley->M");
        Feedback mToPeer = seed(manager, peerRecruit, FeedbackDirection.MANAGER_TO_RECRUIT, 3, "M->Pat");
        Feedback other = seed(otherManager, otherRecruit, FeedbackDirection.MANAGER_TO_RECRUIT, 2, "Team2");

        list(recruitToken, Map.of())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.items[*].id").value(containsInAnyOrder(
                        mToR.getId().intValue(), rToM.getId().intValue())));
        list(peerRecruitToken, Map.of())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(mToPeer.getId()));
        list(managerToken, Map.of())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.items[*].id").value(containsInAnyOrder(
                        mToR.getId().intValue(), rToM.getId().intValue(), mToPeer.getId().intValue())));
        list(otherManagerToken, Map.of())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(other.getId()));
        list(adminToken, Map.of()).andExpect(jsonPath("$.totalElements").value(4));
    }

    @Test
    @DisplayName("TC-FB-006 direction filter returns only matching entries")
    void directionFilter() throws Exception {
        seed(manager, recruit, FeedbackDirection.MANAGER_TO_RECRUIT, 5, "M->Riley");
        seed(manager, peerRecruit, FeedbackDirection.MANAGER_TO_RECRUIT, 3, "M->Pat");
        Feedback rToM = seed(recruit, manager, FeedbackDirection.RECRUIT_TO_MANAGER, 4, "Riley->M");

        list(managerToken, Map.of("direction", "MANAGER_TO_RECRUIT"))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.items[*].direction").value(everyItem(is("MANAGER_TO_RECRUIT"))));
        list(managerToken, Map.of("direction", "RECRUIT_TO_MANAGER"))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(rToM.getId()));
        list(recruitToken, Map.of("direction", "MANAGER_TO_RECRUIT"))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].body").value("M->Riley"));
    }

    @Test
    @DisplayName("TC-FB-006 recipientId and authorId filters (alone and combined) narrow the list")
    void recipientAndAuthorFilters() throws Exception {
        Feedback mToR = seed(manager, recruit, FeedbackDirection.MANAGER_TO_RECRUIT, 5, "M->Riley");
        Feedback mToPeer = seed(manager, peerRecruit, FeedbackDirection.MANAGER_TO_RECRUIT, 3, "M->Pat");
        Feedback rToM = seed(recruit, manager, FeedbackDirection.RECRUIT_TO_MANAGER, 4, "Riley->M");
        Feedback peerToM = seed(peerRecruit, manager, FeedbackDirection.RECRUIT_TO_MANAGER, null, "Pat->M");

        list(managerToken, Map.of("recipientId", peerRecruit.getId().toString()))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(mToPeer.getId()));
        list(managerToken, Map.of("authorId", manager.getId().toString()))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.items[*].id").value(containsInAnyOrder(
                        mToR.getId().intValue(), mToPeer.getId().intValue())));
        list(managerToken, Map.of("recipientId", manager.getId().toString()))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.items[*].id").value(containsInAnyOrder(
                        rToM.getId().intValue(), peerToM.getId().intValue())));
        list(adminToken, Map.of(
                        "direction", "RECRUIT_TO_MANAGER",
                        "recipientId", manager.getId().toString(),
                        "authorId", recruit.getId().toString()))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(rToM.getId()))
                .andExpect(jsonPath("$.items[0].authorName").value("Riley Rookie"))
                .andExpect(jsonPath("$.items[0].recipientName").value("Mona Mentor"));
    }

    @Test
    @DisplayName("TC-FB-006 filters cannot widen scope: out-of-scope recipientId/authorId return an empty page")
    void filtersDoNotLeakOutOfScope() throws Exception {
        seed(manager, recruit, FeedbackDirection.MANAGER_TO_RECRUIT, 5, "M->Riley");
        seed(otherManager, otherRecruit, FeedbackDirection.MANAGER_TO_RECRUIT, 2, "Team2");

        list(managerToken, Map.of("recipientId", otherRecruit.getId().toString()))
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.items.length()").value(0));
        list(recruitToken, Map.of("authorId", otherManager.getId().toString()))
                .andExpect(jsonPath("$.totalElements").value(0));
        list(peerRecruitToken, Map.of("recipientId", recruit.getId().toString()))
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    @DisplayName("TC-FB-006 GET by id: author, recipient, recipient's manager and admin get 200")
    void getByIdInScope() throws Exception {
        Feedback rToM = seed(recruit, manager, FeedbackDirection.RECRUIT_TO_MANAGER, 4, "Riley->M");
        Feedback priorManager = seed(otherManager, recruit, FeedbackDirection.MANAGER_TO_RECRUIT, 3, "Prior mgr");

        for (String token : new String[] {recruitToken, managerToken, adminToken}) {
            mockMvc.perform(authorized(get(FEEDBACK_BY_ID, rToM.getId()), token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(rToM.getId()))
                    .andExpect(jsonPath("$.direction").value("RECRUIT_TO_MANAGER"))
                    .andExpect(jsonPath("$.authorName").value("Riley Rookie"))
                    .andExpect(jsonPath("$.recipientName").value("Mona Mentor"));
        }
        // Current manager of the recipient sees feedback written by a previous manager; the author still sees it.
        mockMvc.perform(authorized(get(FEEDBACK_BY_ID, priorManager.getId()), managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authorName").value("Olive Other"));
        mockMvc.perform(authorized(get(FEEDBACK_BY_ID, priorManager.getId()), otherManagerToken))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("TC-FB-006 GET by id by an unrelated user returns 404 problem+json (no 403 leak)")
    void getByIdOutOfScopeIs404() throws Exception {
        Feedback mToR = seed(manager, recruit, FeedbackDirection.MANAGER_TO_RECRUIT, 5, "Private to team");

        expectProblem(mockMvc.perform(authorized(get(FEEDBACK_BY_ID, mToR.getId()), otherManagerToken)), 404);
        expectProblem(mockMvc.perform(authorized(get(FEEDBACK_BY_ID, mToR.getId()), otherRecruitToken)), 404);
        expectProblem(mockMvc.perform(authorized(get(FEEDBACK_BY_ID, mToR.getId()), peerRecruitToken)), 404);
        expectProblem(mockMvc.perform(authorized(get(FEEDBACK_BY_ID, 999_999L), managerToken)), 404);
    }

    @Test
    @DisplayName("TC-FB-006 list pages and sorts by createdAt desc by default; supports explicit sort")
    void listPaginationAndSort() throws Exception {
        Feedback first = seed(manager, recruit, FeedbackDirection.MANAGER_TO_RECRUIT, 1, "first");
        Feedback second = seed(manager, recruit, FeedbackDirection.MANAGER_TO_RECRUIT, 2, "second");
        Feedback third = seed(manager, recruit, FeedbackDirection.MANAGER_TO_RECRUIT, 3, "third");

        list(recruitToken, Map.of("page", "0", "size", "2", "sort", "id,desc"))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].id").value(third.getId()))
                .andExpect(jsonPath("$.items[1].id").value(second.getId()));
        list(recruitToken, Map.of("page", "1", "size", "2", "sort", "id,desc"))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(first.getId()));
        list(recruitToken, Map.of("sort", "rating,asc"))
                .andExpect(jsonPath("$.items[0].rating").value(1))
                .andExpect(jsonPath("$.items[2].rating").value(3));
    }

    @Test
    @DisplayName("TC-FB-006 invalid direction value or unsupported sort field is rejected with 400 problem+json")
    void invalidListParamsAre400() throws Exception {
        expectProblem(mockMvc.perform(authorized(get(FEEDBACK), managerToken).param("direction", "SIDEWAYS")), 400);
        expectProblem(mockMvc.perform(authorized(get(FEEDBACK), managerToken).param("sort", "body,asc")), 400)
                .andExpect(jsonPath("$.errors[0].field").value("sort"));
    }

    // ---------------------------------------------------------------- helpers

    private User createUser(String fullName, Role role, Long managerId) {
        User user = new User(uniqueEmail(), passwordEncoder.encode(DEV_PASSWORD), fullName, role);
        user.setManagerId(managerId);
        user.setMustChangePassword(false);
        return userRepository.save(user);
    }

    private Feedback seed(User author, User recipient, FeedbackDirection direction, Integer rating, String text) {
        Short stored = rating == null ? null : rating.shortValue();
        return feedbackRepository.save(new Feedback(author.getId(), recipient.getId(), direction, stored, text));
    }

    private static Map<String, Object> body(Long recipientId, String text, Integer rating) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("recipientId", recipientId);
        payload.put("body", text);
        if (rating != null) {
            payload.put("rating", rating);
        }
        return payload;
    }

    private static MockHttpServletRequestBuilder authorized(MockHttpServletRequestBuilder request, String token) {
        return request.header(HttpHeaders.AUTHORIZATION, bearer(token));
    }

    private ResultActions createFeedback(String token, Map<String, Object> payload) throws Exception {
        return mockMvc.perform(authorized(post(FEEDBACK), token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(payload)));
    }

    private ResultActions list(String token, Map<String, String> params) throws Exception {
        MockHttpServletRequestBuilder request = authorized(get(FEEDBACK), token);
        params.forEach(request::param);
        return mockMvc.perform(request).andExpect(status().isOk());
    }

    private static ResultActions expectProblem(ResultActions result, int status) throws Exception {
        return result.andExpect(status().is(status))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(status));
    }

    private static long idOf(ResultActions result) throws Exception {
        return read(result.andReturn().getResponse().getContentAsString()).get("id").asLong();
    }
}

/** Runs {@link FeedbackApiTestSuite} under Surefire's default {@code *Test} include pattern. */
@DisplayName("Feedback API (TC-FB)")
class FeedbackApiTestSuiteTest extends FeedbackApiTestSuite {}
