package com.codev.diary.feedback;

import static com.codev.diary.support.AuthTestSupport.ADMIN;
import static com.codev.diary.support.AuthTestSupport.DEV_PASSWORD;
import static com.codev.diary.support.AuthTestSupport.accessToken;
import static com.codev.diary.support.AuthTestSupport.bearer;
import static com.codev.diary.support.AuthTestSupport.json;
import static com.codev.diary.support.AuthTestSupport.read;
import static com.codev.diary.support.AuthTestSupport.uniqueEmail;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.codev.diary.security.Role;
import com.codev.diary.users.User;
import com.codev.diary.users.UserRepository;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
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
import tools.jackson.databind.JsonNode;

/**
 * API-level tests for anonymous recruit-to-manager feedback covering TC-ANON-001..TC-ANON-009:
 * real JWTs, the full Spring Security chain via MockMvc, and the Flyway-migrated H2 schema.
 */
@SpringBootTest
@AutoConfigureMockMvc
@DisplayName("Anonymous Feedback API (TC-ANON)")
class AnonymousFeedbackApiTestSuite {

    private static final String FEEDBACK = "/api/v1/feedback";
    private static final String FEEDBACK_BY_ID = "/api/v1/feedback/{id}";
    private static final String ANONYMOUS_SUMMARY = "/api/v1/feedback/anonymous-summary";
    private static final String FEEDBACK_REPORT = "/api/v1/reports/feedback";
    private static final String TEXT_CSV = "text/csv";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private FeedbackRepository feedbackRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private final List<Long> createdUserIds = new ArrayList<>();

    private User manager;
    private User recruit1;
    private User recruit2;
    private User otherManager;
    private User otherRecruit;

    private String adminToken;
    private String managerToken;
    private String recruit1Token;
    private String recruit2Token;
    private String otherManagerToken;
    private String otherRecruitToken;

    @BeforeEach
    void setUp() throws Exception {
        feedbackRepository.deleteAll();
        createdUserIds.clear();

        // Dedicated teams keep the shared dev seed team untouched; default cohort size is 2 (< 3).
        manager = createUser("Maya Manager", Role.MANAGER, null, true);
        recruit1 = createUser("Robin RecruitOne", Role.RECRUIT, manager.getId(), true);
        recruit2 = createUser("Sam RecruitTwo", Role.RECRUIT, manager.getId(), true);
        otherManager = createUser("Oscar OtherMgr", Role.MANAGER, null, true);
        otherRecruit = createUser("Uma Outsider", Role.RECRUIT, otherManager.getId(), true);

        adminToken = accessToken(mockMvc, ADMIN);
        managerToken = accessToken(mockMvc, manager.getEmail());
        recruit1Token = accessToken(mockMvc, recruit1.getEmail());
        recruit2Token = accessToken(mockMvc, recruit2.getEmail());
        otherManagerToken = accessToken(mockMvc, otherManager.getEmail());
        otherRecruitToken = accessToken(mockMvc, otherRecruit.getEmail());
    }

    @AfterEach
    void tearDown() {
        feedbackRepository.deleteAll();
        // Delete recruits before managers to satisfy fk_users_manager.
        for (int i = createdUserIds.size() - 1; i >= 0; i--) {
            userRepository.deleteById(createdUserIds.get(i));
        }
        createdUserIds.clear();
    }

    // ---------------------------------------------------------------- TC-ANON-001 recruit submission & self-view

    @Test
    @DisplayName("TC-ANON-001 recruit submits anonymous feedback and sees it in own list and get with anonymous=true")
    void recruitSubmitsAnonymousFeedbackAndSeesOwnEntry() throws Exception {
        long anonId = idOf(createFeedback(
                        recruit1Token, payload(manager.getId(), "Onboarding pace is a bit fast.", 4, true))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.authorId").value(recruit1.getId()))
                .andExpect(jsonPath("$.authorName").value("Robin RecruitOne"))
                .andExpect(jsonPath("$.recipientId").value(manager.getId()))
                .andExpect(jsonPath("$.recipientName").value("Maya Manager"))
                .andExpect(jsonPath("$.direction").value("RECRUIT_TO_MANAGER"))
                .andExpect(jsonPath("$.rating").value(4))
                .andExpect(jsonPath("$.body").value("Onboarding pace is a bit fast."))
                .andExpect(jsonPath("$.anonymous").value(true))
                .andExpect(jsonPath("$.createdAt").isNotEmpty()));

        Feedback stored = feedbackRepository.findById(anonId).orElseThrow();
        assertThat(stored.isAnonymous()).isTrue();
        assertThat(stored.getDirection()).isEqualTo(FeedbackDirection.RECRUIT_TO_MANAGER);
        assertThat(stored.getAuthorId()).isEqualTo(recruit1.getId());

        // Recruit sees their own anonymous entry in GET /api/v1/feedback
        mockMvc.perform(authorized(get(FEEDBACK), recruit1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(anonId))
                .andExpect(jsonPath("$.items[0].anonymous").value(true))
                .andExpect(jsonPath("$.items[0].authorId").value(recruit1.getId()))
                .andExpect(jsonPath("$.items[0].authorName").value("Robin RecruitOne"));

        // Recruit sees their own anonymous entry in GET /api/v1/feedback/{id}
        mockMvc.perform(authorized(get(FEEDBACK_BY_ID, anonId), recruit1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(anonId))
                .andExpect(jsonPath("$.anonymous").value(true))
                .andExpect(jsonPath("$.authorId").value(recruit1.getId()))
                .andExpect(jsonPath("$.body").value("Onboarding pace is a bit fast."));

        // Peer recruit cannot see recruit1's anonymous feedback (404)
        expectProblem(mockMvc.perform(authorized(get(FEEDBACK_BY_ID, anonId), recruit2Token)), 404);
    }

    // ---------------------------------------------------------------- TC-ANON-002 manager rejected for anonymous=true

    @Test
    @DisplayName("TC-ANON-002 manager submitting anonymous=true is rejected with 400 application/problem+json")
    void managerSubmittingAnonymousIsRejectedWith400() throws Exception {
        expectProblem(
                        createFeedback(managerToken, payload(recruit1.getId(), "Anonymous manager note", 5, true)),
                        400)
                .andExpect(jsonPath("$.errors[0].field").value("anonymous"));

        assertThat(feedbackRepository.count()).isZero();
    }

    // ---------------------------------------------------------------- TC-ANON-003 manager excluded & 404 oracle prevention

    @Test
    @DisplayName("TC-ANON-003 manager list excludes anonymous entries and get by id returns 404 (no 403 oracle)")
    void managerListExcludesAnonymousAndGetByIdReturns404() throws Exception {
        long anonId = idOf(createFeedback(
                        recruit1Token, payload(manager.getId(), "Private anonymous concern", 2, true))
                .andExpect(status().isCreated()));
        long regularId = idOf(createFeedback(
                        recruit1Token, payload(manager.getId(), "Public regular feedback", 5, false))
                .andExpect(status().isCreated()));

        // Manager list returns only the non-anonymous entry
        mockMvc.perform(authorized(get(FEEDBACK), managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(regularId))
                .andExpect(jsonPath("$.items[0].anonymous").value(false));

        // Manager can fetch the non-anonymous entry
        mockMvc.perform(authorized(get(FEEDBACK_BY_ID, regularId), managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(regularId));

        // Manager fetching the anonymous entry gets 404 problem+json (never 403)
        expectProblem(mockMvc.perform(authorized(get(FEEDBACK_BY_ID, anonId), managerToken)), 404);

        // Unrelated manager also gets 404 problem+json
        expectProblem(mockMvc.perform(authorized(get(FEEDBACK_BY_ID, anonId), otherManagerToken)), 404);
    }

    // ---------------------------------------------------------------- TC-ANON-004 authorId probing blocked

    @Test
    @DisplayName("TC-ANON-004 manager and admin probing GET /api/v1/feedback?authorId=<recruitId> get 0 anonymous entries")
    void managerAndAdminProbingByAuthorIdReturnZeroAnonymousEntries() throws Exception {
        createFeedback(recruit1Token, payload(manager.getId(), "Secret anonymous entry", 3, true))
                .andExpect(status().isCreated());
        long regularId = idOf(createFeedback(
                        recruit1Token, payload(manager.getId(), "Visible non-anonymous entry", 5, false))
                .andExpect(status().isCreated()));

        // Manager probing by authorId sees only the non-anonymous entry
        mockMvc.perform(authorized(get(FEEDBACK), managerToken).param("authorId", String.valueOf(recruit1.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(regularId))
                .andExpect(jsonPath("$.items[0].anonymous").value(false));

        // Admin probing by authorId also sees 0 anonymous entries (cannot de-anonymize via authorId filter)
        mockMvc.perform(authorized(get(FEEDBACK), adminToken).param("authorId", String.valueOf(recruit1.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(regularId))
                .andExpect(jsonPath("$.items[0].anonymous").value(false));

        // Recruit2 submits ONLY anonymous feedback; probing recruit2's authorId returns 0 items for both roles
        createFeedback(recruit2Token, payload(manager.getId(), "Recruit2 anonymous only", 4, true))
                .andExpect(status().isCreated());

        mockMvc.perform(authorized(get(FEEDBACK), managerToken).param("authorId", String.valueOf(recruit2.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.items", empty()));

        mockMvc.perform(authorized(get(FEEDBACK), adminToken).param("authorId", String.valueOf(recruit2.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.items", empty()));

        // Recruit2 querying their own authorId still sees their own anonymous entry
        mockMvc.perform(authorized(get(FEEDBACK), recruit2Token).param("authorId", String.valueOf(recruit2.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].anonymous").value(true));
    }

    // ---------------------------------------------------------------- TC-ANON-005 cohort < 3 suppressed

    @Test
    @DisplayName("TC-ANON-005 cohort < 3 active recruits suppresses anonymous-summary with null stats and empty comments")
    void cohortBelowThreeSuppressesAnonymousSummary() throws Exception {
        // Add an inactive 3rd recruit to confirm only active recruits count toward the cohort threshold
        createUser("Ivy Inactive", Role.RECRUIT, manager.getId(), false);

        createFeedback(recruit1Token, payload(manager.getId(), "Needs better docs", 3, true))
                .andExpect(status().isCreated());
        createFeedback(recruit2Token, payload(manager.getId(), "Setup took two days", 2, true))
                .andExpect(status().isCreated());

        mockMvc.perform(authorized(get(ANONYMOUS_SUMMARY), managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eligible").value(false))
                .andExpect(jsonPath("$.minCohortSize").value(3))
                .andExpect(jsonPath("$.cohortSize").value(2))
                .andExpect(jsonPath("$.feedbackCount").value(nullValue()))
                .andExpect(jsonPath("$.ratedFeedbackCount").value(nullValue()))
                .andExpect(jsonPath("$.averageRating").value(nullValue()))
                .andExpect(jsonPath("$.comments", empty()));

        // Recruits are not authorized to call anonymous-summary
        mockMvc.perform(authorized(get(ANONYMOUS_SUMMARY), recruit1Token))
                .andExpect(status().isForbidden());
    }

    // ---------------------------------------------------------------- TC-ANON-006 cohort >= 3 eligible summary

    @Test
    @DisplayName("TC-ANON-006 cohort >= 3 active recruits returns eligible anonymous-summary with plain string comments")
    void cohortAtLeastThreeReturnsEligibleAnonymousSummaryWithPlainStringsOnly() throws Exception {
        User recruit3 = createUser("Taylor RecruitThree", Role.RECRUIT, manager.getId(), true);
        String recruit3Token = accessToken(mockMvc, recruit3.getEmail());

        String comment1 = "Clearer weekly goals would help.";
        String comment2 = "Pairing sessions have been super useful.";
        String comment3 = "More time for architecture walkthroughs.";

        // 3 anonymous entries for manager: two rated (5 and 4 -> avg 4.5), one unrated
        createFeedback(recruit1Token, payload(manager.getId(), comment1, 5, true)).andExpect(status().isCreated());
        createFeedback(recruit2Token, payload(manager.getId(), comment2, 4, true)).andExpect(status().isCreated());
        createFeedback(recruit3Token, payload(manager.getId(), comment3, null, true)).andExpect(status().isCreated());

        // Non-anonymous entry for same manager must not be counted in anonymous-summary
        createFeedback(recruit1Token, payload(manager.getId(), "Regular non-anon comment", 1, false))
                .andExpect(status().isCreated());
        // Anonymous entry for another manager must not leak into this manager's summary
        createFeedback(otherRecruitToken, payload(otherManager.getId(), "Other team secret", 1, true))
                .andExpect(status().isCreated());

        String rawResponse = mockMvc.perform(authorized(get(ANONYMOUS_SUMMARY), managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eligible").value(true))
                .andExpect(jsonPath("$.minCohortSize").value(3))
                .andExpect(jsonPath("$.cohortSize").value(3))
                .andExpect(jsonPath("$.feedbackCount").value(3))
                .andExpect(jsonPath("$.ratedFeedbackCount").value(2))
                .andExpect(jsonPath("$.averageRating").value(4.5))
                .andExpect(jsonPath("$.comments", containsInAnyOrder(comment1, comment2, comment3)))
                .andReturn()
                .getResponse()
                .getContentAsString();

        JsonNode root = read(rawResponse);
        JsonNode commentsNode = root.get("comments");
        assertThat(commentsNode.isArray()).isTrue();
        assertThat(commentsNode.size()).isEqualTo(3);
        for (JsonNode item : commentsNode) {
            assertThat(item.isString()).isTrue();
        }

        // Verify no author metadata, identifiers, or timestamps leak into the summary payload
        assertThat(rawResponse)
                .doesNotContain("authorId")
                .doesNotContain("authorName")
                .doesNotContain("email")
                .doesNotContain("createdAt")
                .doesNotContain("\"id\"")
                .doesNotContain(recruit1.getFullName())
                .doesNotContain(recruit1.getEmail())
                .doesNotContain(recruit2.getFullName())
                .doesNotContain(recruit2.getEmail())
                .doesNotContain(recruit3.getFullName())
                .doesNotContain(recruit3.getEmail())
                .doesNotContain("Other team secret")
                .doesNotContain("Regular non-anon comment");
    }

    // ---------------------------------------------------------------- TC-ANON-007 JSON feedback report

    @Test
    @DisplayName("TC-ANON-007 GET /api/v1/reports/feedback excludes anonymous from items[], populates summary when cohort>=3, suppresses on ?recruitId=")
    void feedbackReportJsonExcludesAnonymousFromItemsAndSuppressesSummaryOnRecruitFilter() throws Exception {
        User recruit3 = createUser("Taylor RecruitThree", Role.RECRUIT, manager.getId(), true);
        String recruit3Token = accessToken(mockMvc, recruit3.getEmail());

        // Non-anonymous manager -> recruit1 feedback (rating 5)
        createFeedback(managerToken, payload(recruit1.getId(), "Solid first PR!", 5, false))
                .andExpect(status().isCreated());

        // Anonymous recruit -> manager feedback (ratings 1, 2, and unrated -> avg 1.5)
        String anon1 = "Anon report comment A";
        String anon2 = "Anon report comment B";
        String anon3 = "Anon report comment C";
        createFeedback(recruit1Token, payload(manager.getId(), anon1, 1, true)).andExpect(status().isCreated());
        createFeedback(recruit2Token, payload(manager.getId(), anon2, 2, true)).andExpect(status().isCreated());
        createFeedback(recruit3Token, payload(manager.getId(), anon3, null, true)).andExpect(status().isCreated());

        // Team-wide JSON report: items[] has zero anonymous delta, anonymousSummary is eligible
        String teamReportBody = mockMvc.perform(authorized(get(FEEDBACK_REPORT), managerToken))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.anonymousSummary.eligible").value(true))
                .andExpect(jsonPath("$.anonymousSummary.minCohortSize").value(3))
                .andExpect(jsonPath("$.anonymousSummary.cohortSize").value(3))
                .andExpect(jsonPath("$.anonymousSummary.feedbackCount").value(3))
                .andExpect(jsonPath("$.anonymousSummary.ratedFeedbackCount").value(2))
                .andExpect(jsonPath("$.anonymousSummary.averageRating").value(1.5))
                .andExpect(jsonPath("$.anonymousSummary.comments", containsInAnyOrder(anon1, anon2, anon3)))
                .andReturn()
                .getResponse()
                .getContentAsString();

        JsonNode items = read(teamReportBody).get("items");
        Map<Long, JsonNode> byRecruitId = new HashMap<>();
        for (JsonNode item : items) {
            byRecruitId.put(item.get("recruitId").asLong(), item);
        }
        assertThat(byRecruitId.get(recruit1.getId()).get("feedbackCount").asLong()).isEqualTo(1L);
        assertThat(byRecruitId.get(recruit1.getId()).get("ratedFeedbackCount").asLong()).isEqualTo(1L);
        assertThat(byRecruitId.get(recruit1.getId()).get("averageRating").asDouble()).isEqualTo(5.0);

        assertThat(byRecruitId.get(recruit2.getId()).get("feedbackCount").asLong()).isZero();
        assertThat(byRecruitId.get(recruit2.getId()).get("ratedFeedbackCount").asLong()).isZero();
        assertThat(byRecruitId.get(recruit2.getId()).get("averageRating").isNull()).isTrue();

        assertThat(byRecruitId.get(recruit3.getId()).get("feedbackCount").asLong()).isZero();
        assertThat(byRecruitId.get(recruit3.getId()).get("ratedFeedbackCount").asLong()).isZero();
        assertThat(byRecruitId.get(recruit3.getId()).get("averageRating").isNull()).isTrue();

        // Filtered by ?recruitId=: anonymousSummary must be suppressed to prevent single-recruit inference
        mockMvc.perform(authorized(get(FEEDBACK_REPORT), managerToken)
                        .param("recruitId", String.valueOf(recruit1.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recruitId").value(recruit1.getId()))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].recruitId").value(recruit1.getId()))
                .andExpect(jsonPath("$.items[0].feedbackCount").value(1))
                .andExpect(jsonPath("$.items[0].averageRating").value(5.0))
                .andExpect(jsonPath("$.anonymousSummary.eligible").value(false))
                .andExpect(jsonPath("$.anonymousSummary.minCohortSize").value(3))
                .andExpect(jsonPath("$.anonymousSummary.cohortSize").value(1))
                .andExpect(jsonPath("$.anonymousSummary.feedbackCount").value(nullValue()))
                .andExpect(jsonPath("$.anonymousSummary.ratedFeedbackCount").value(nullValue()))
                .andExpect(jsonPath("$.anonymousSummary.averageRating").value(nullValue()))
                .andExpect(jsonPath("$.anonymousSummary.comments", empty()));
    }

    // ---------------------------------------------------------------- TC-ANON-008 CSV feedback report

    @Test
    @DisplayName("TC-ANON-008 GET /api/v1/reports/feedback with Accept: text/csv excludes anonymous feedback and leaks no anonymous info")
    void feedbackReportCsvExcludesAnonymousAndNeverLeaksAnonymousAuthorInfo() throws Exception {
        User recruit3 = createUser("Taylor RecruitThree", Role.RECRUIT, manager.getId(), true);
        String recruit3Token = accessToken(mockMvc, recruit3.getEmail());

        createFeedback(managerToken, payload(recruit1.getId(), "Regular feedback for CSV", 4, false))
                .andExpect(status().isCreated());

        String secretComment1 = "Confidential anonymous CSV comment 1";
        String secretComment2 = "Confidential anonymous CSV comment 2";
        String secretComment3 = "Confidential anonymous CSV comment 3";
        createFeedback(recruit1Token, payload(manager.getId(), secretComment1, 1, true)).andExpect(status().isCreated());
        createFeedback(recruit2Token, payload(manager.getId(), secretComment2, 2, true)).andExpect(status().isCreated());
        createFeedback(recruit3Token, payload(manager.getId(), secretComment3, 3, true)).andExpect(status().isCreated());

        String csv = mockMvc.perform(authorized(get(FEEDBACK_REPORT), managerToken).header(HttpHeaders.ACCEPT, TEXT_CSV))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(TEXT_CSV))
                .andReturn()
                .getResponse()
                .getContentAsString();

        String[] lines = csv.split("\r\n");
        assertThat(lines[0]).isEqualTo("recruitId,fullName,email,feedbackCount,ratedFeedbackCount,averageRating");
        // Header + 3 recruit rows only
        assertThat(lines).hasSize(4);

        // Recruit1 has only the 1 non-anonymous feedback (rating 4.0); recruit2 and recruit3 have 0
        assertThat(csv)
                .contains(recruit1.getId() + ",Robin RecruitOne," + recruit1.getEmail() + ",1,1,4.0")
                .contains(recruit2.getId() + ",Sam RecruitTwo," + recruit2.getEmail() + ",0,0,")
                .contains(recruit3.getId() + ",Taylor RecruitThree," + recruit3.getEmail() + ",0,0,");

        // No anonymous comments or anonymous-summary rows appear in CSV
        assertThat(csv)
                .doesNotContain(secretComment1)
                .doesNotContain(secretComment2)
                .doesNotContain(secretComment3)
                .doesNotContain("Anonymous");
    }

    // ---------------------------------------------------------------- TC-ANON-009 admin masked view

    @Test
    @DisplayName("TC-ANON-009 admin viewing GET /api/v1/feedback and GET /api/v1/feedback/{id} sees authorId=null, authorName=Anonymous, and no recruit identity")
    void adminViewsAnonymousFeedbackWithMaskedAuthor() throws Exception {
        long anonId = idOf(createFeedback(
                        recruit1Token, payload(manager.getId(), "Anonymous feedback for admin moderation", 3, true))
                .andExpect(status().isCreated()));
        long regularId = idOf(createFeedback(
                        recruit1Token, payload(manager.getId(), "Non-anonymous feedback for comparison", 5, false))
                .andExpect(status().isCreated()));

        // Admin GET /api/v1/feedback list masks author on anonymous row only
        String listBody = mockMvc.perform(authorized(get(FEEDBACK), adminToken)
                        .param("recipientId", String.valueOf(manager.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andReturn()
                .getResponse()
                .getContentAsString();

        JsonNode items = read(listBody).get("items");
        JsonNode anonItem = null;
        JsonNode regularItem = null;
        for (JsonNode item : items) {
            if (item.get("id").asLong() == anonId) {
                anonItem = item;
            } else if (item.get("id").asLong() == regularId) {
                regularItem = item;
            }
        }
        assertThat(anonItem).isNotNull();
        assertThat(anonItem.get("anonymous").asBoolean()).isTrue();
        assertThat(anonItem.get("authorId").isNull()).isTrue();
        assertThat(anonItem.get("authorName").asString()).isEqualTo("Anonymous");
        assertThat(anonItem.get("recipientId").asLong()).isEqualTo(manager.getId());
        assertThat(anonItem.toString())
                .doesNotContain(recruit1.getFullName())
                .doesNotContain(recruit1.getEmail());

        assertThat(regularItem).isNotNull();
        assertThat(regularItem.get("anonymous").asBoolean()).isFalse();
        assertThat(regularItem.get("authorId").asLong()).isEqualTo(recruit1.getId());
        assertThat(regularItem.get("authorName").asString()).isEqualTo(recruit1.getFullName());

        // Admin GET /api/v1/feedback/{id} masks author on anonymous entry
        String singleBody = mockMvc.perform(authorized(get(FEEDBACK_BY_ID, anonId), adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(anonId))
                .andExpect(jsonPath("$.anonymous").value(true))
                .andExpect(jsonPath("$.authorId").value(nullValue()))
                .andExpect(jsonPath("$.authorName").value("Anonymous"))
                .andExpect(jsonPath("$.recipientId").value(manager.getId()))
                .andExpect(jsonPath("$.recipientName").value("Maya Manager"))
                .andExpect(jsonPath("$.body").value("Anonymous feedback for admin moderation"))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(singleBody)
                .doesNotContain(recruit1.getFullName())
                .doesNotContain(recruit1.getEmail())
                .doesNotContain("\"authorId\":" + recruit1.getId());
    }

    // ---------------------------------------------------------------- helpers

    private User createUser(String fullName, Role role, Long managerId, boolean active) {
        User user = new User(uniqueEmail(), passwordEncoder.encode(DEV_PASSWORD), fullName, role);
        user.setManagerId(managerId);
        user.setActive(active);
        user.setMustChangePassword(false);
        User saved = userRepository.save(user);
        createdUserIds.add(saved.getId());
        return saved;
    }

    private static Map<String, Object> payload(Long recipientId, String body, Integer rating, Boolean anonymous) {
        Map<String, Object> map = new HashMap<>();
        map.put("recipientId", recipientId);
        map.put("body", body);
        if (rating != null) {
            map.put("rating", rating);
        }
        if (anonymous != null) {
            map.put("anonymous", anonymous);
        }
        return map;
    }

    private static MockHttpServletRequestBuilder authorized(MockHttpServletRequestBuilder request, String token) {
        return request.header(HttpHeaders.AUTHORIZATION, bearer(token));
    }

    private ResultActions createFeedback(String token, Map<String, Object> body) throws Exception {
        return mockMvc.perform(authorized(post(FEEDBACK), token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(body)));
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
