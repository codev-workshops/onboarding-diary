package com.codev.diary.search;

import static com.codev.diary.support.AuthTestSupport.ADMIN;
import static com.codev.diary.support.AuthTestSupport.DEV_PASSWORD;
import static com.codev.diary.support.AuthTestSupport.accessToken;
import static com.codev.diary.support.AuthTestSupport.bearer;
import static com.codev.diary.support.AuthTestSupport.json;
import static com.codev.diary.support.AuthTestSupport.read;
import static com.codev.diary.support.AuthTestSupport.uniqueEmail;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;

/**
 * Comprehensive MockMvc + H2 + Flyway API tests for {@code GET /api/v1/search} covering TC-SRCH-001..TC-SRCH-008.
 * Uses dedicated test users and tracks every inserted record for {@code @AfterEach} cleanup so dev seed accounts and
 * sibling test suites stay isolated.
 */
@SpringBootTest
@AutoConfigureMockMvc
@DisplayName("Search API (TC-SRCH)")
class SearchApiTestSuite {

    private static final String SEARCH_ENDPOINT = "/api/v1/search";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final List<Long> createdTaskIds = new ArrayList<>();
    private final List<Long> createdIssueIds = new ArrayList<>();
    private final List<Long> createdFeedbackIds = new ArrayList<>();
    private final List<Long> createdNoteIds = new ArrayList<>();
    private final List<Long> createdUserIds = new ArrayList<>();

    private long adminId;
    private String adminToken;

    private long manager1Id;
    private String manager1Token;
    private long recruit1Id;
    private String recruit1Token;
    private long peerRecruitId;

    private long manager2Id;
    private long recruit2Id;
    private long unassignedRecruitId;

    @BeforeEach
    void setUp() throws Exception {
        adminId = userIdByEmail(ADMIN);
        adminToken = accessToken(mockMvc, ADMIN);

        // Dedicated teams keep the dev seed manager's recruit count untouched for other suites.
        String manager1Email = uniqueEmail();
        manager1Id = createUserAsAdmin(manager1Email, "Search Manager One", "MANAGER", null);
        manager1Token = accessToken(mockMvc, manager1Email);

        String recruit1Email = uniqueEmail();
        recruit1Id = createUserAsAdmin(recruit1Email, "Search Recruit One", "RECRUIT", manager1Id);
        recruit1Token = accessToken(mockMvc, recruit1Email);

        peerRecruitId = createUserAsAdmin(uniqueEmail(), "Search Peer Recruit", "RECRUIT", manager1Id);

        manager2Id = createUserAsAdmin(uniqueEmail(), "Search Manager Two", "MANAGER", null);
        recruit2Id = createUserAsAdmin(uniqueEmail(), "Search Recruit Two", "RECRUIT", manager2Id);

        unassignedRecruitId = createUserAsAdmin(uniqueEmail(), "Search Unassigned Recruit", "RECRUIT", null);
    }

    @AfterEach
    void tearDown() {
        deleteByIds("notes", createdNoteIds);
        deleteByIds("feedback", createdFeedbackIds);
        deleteByIds("issues", createdIssueIds);
        deleteByIds("tasks", createdTaskIds);

        if (!createdUserIds.isEmpty()) {
            for (Long userId : createdUserIds) {
                jdbcTemplate.update("DELETE FROM password_reset_tokens WHERE user_id = ?", userId);
                jdbcTemplate.update("DELETE FROM refresh_tokens WHERE user_id = ?", userId);
                jdbcTemplate.update("UPDATE users SET manager_id = NULL WHERE id = ?", userId);
            }
            for (Long userId : createdUserIds) {
                jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
            }
            createdUserIds.clear();
        }
    }

    // ---------------------------------------------------------------- TC-SRCH-001

    @Test
    @DisplayName("TC-SRCH-001 Cross-type grouped search returns plain-text snippets, 0-based [start, end) highlights, and deep-link targetUrls")
    void tcSrch001CrossTypeGroupedSearchSnippetsHighlightsAndTargetUrls() throws Exception {
        String keyword = "zephyr";
        LocalDateTime ts = LocalDateTime.of(2026, 6, 10, 9, 30);
        LocalDate noteDate = LocalDate.of(2026, 6, 10);

        String longPrefix = "Onboarding checklist step completed ahead of schedule with detailed environment notes and team review. ";
        String longSuffix = " Follow-up verification scheduled after pairing session with mentor next week to confirm stability.";

        long taskId = insertTask(
                recruit1Id,
                recruit1Id,
                "Configure Zephyr pipeline and zephyr runner",
                longPrefix + "Enable ZEPHYR caching for faster local builds." + longSuffix,
                ts);
        long issueId = insertIssue(
                recruit1Id,
                manager1Id,
                "Zephyr VPN timeout",
                "Connection drops whenever Zephyr proxy reconnects under load.",
                ts.plusMinutes(1));
        long feedbackId = insertFeedback(
                manager1Id,
                recruit1Id,
                "MANAGER_TO_RECRUIT",
                5,
                "Strong Zephyr debugging and clear documentation of the Zephyr fix.",
                false,
                ts.plusMinutes(2));
        long noteId = insertNote(
                recruit1Id,
                noteDate,
                "Zephyr reflection",
                "Learned how Zephyr integrates with CI.",
                true,
                ts.plusMinutes(3));

        JsonNode res = performSearch(recruit1Token, get(SEARCH_ENDPOINT).param("q", keyword));

        assertThat(res.get("query").asString()).isEqualTo(keyword);
        assertThat(res.get("totalMatches").asLong()).isEqualTo(4L);
        assertThat(res.get("groups").size()).isEqualTo(4);
        assertThat(groupTypes(res)).containsExactly("TASK", "ISSUE", "FEEDBACK", "NOTE");

        // TASK hit: verify multiple title highlights, centered plain-text snippet, and targetUrl
        JsonNode taskGroup = findGroup(res, "TASK");
        assertThat(taskGroup.get("totalCount").asLong()).isEqualTo(1L);
        JsonNode taskHit = taskGroup.get("items").get(0);
        assertThat(taskHit.get("id").asLong()).isEqualTo(taskId);
        assertThat(taskHit.get("type").asString()).isEqualTo("TASK");
        assertThat(taskHit.get("targetUrl").asString()).isEqualTo("/tasks?highlight=" + taskId);
        assertThat(taskHit.get("timestamp").asString()).isNotBlank();
        assertThat(taskHit.get("subtitle").asString()).contains("TODO").contains("ACCESS_SETUP");
        assertValidHighlights(taskHit.get("title").asString(), taskHit.get("titleHighlights"), keyword, 2);
        String taskSnippet = taskHit.get("snippet").asString();
        assertPlainTextSnippet(taskSnippet);
        assertThat(taskSnippet).contains("…");
        assertValidHighlights(taskSnippet, taskHit.get("snippetHighlights"), keyword, 1);

        // ISSUE hit
        JsonNode issueGroup = findGroup(res, "ISSUE");
        assertThat(issueGroup.get("totalCount").asLong()).isEqualTo(1L);
        JsonNode issueHit = issueGroup.get("items").get(0);
        assertThat(issueHit.get("id").asLong()).isEqualTo(issueId);
        assertThat(issueHit.get("type").asString()).isEqualTo("ISSUE");
        assertThat(issueHit.get("targetUrl").asString()).isEqualTo("/issues/" + issueId);
        assertPlainTextSnippet(issueHit.get("snippet").asString());
        assertValidHighlights(issueHit.get("title").asString(), issueHit.get("titleHighlights"), keyword, 1);
        assertValidHighlights(issueHit.get("snippet").asString(), issueHit.get("snippetHighlights"), keyword, 1);

        // FEEDBACK hit
        JsonNode feedbackGroup = findGroup(res, "FEEDBACK");
        assertThat(feedbackGroup.get("totalCount").asLong()).isEqualTo(1L);
        JsonNode feedbackHit = feedbackGroup.get("items").get(0);
        assertThat(feedbackHit.get("id").asLong()).isEqualTo(feedbackId);
        assertThat(feedbackHit.get("type").asString()).isEqualTo("FEEDBACK");
        assertThat(feedbackHit.get("targetUrl").asString()).isEqualTo("/feedback?highlight=" + feedbackId);
        assertThat(feedbackHit.get("subtitle").asString()).isEqualTo("MANAGER_TO_RECRUIT · 5/5");
        assertPlainTextSnippet(feedbackHit.get("snippet").asString());
        assertValidHighlights(feedbackHit.get("snippet").asString(), feedbackHit.get("snippetHighlights"), keyword, 2);

        // NOTE hit
        JsonNode noteGroup = findGroup(res, "NOTE");
        assertThat(noteGroup.get("totalCount").asLong()).isEqualTo(1L);
        JsonNode noteHit = noteGroup.get("items").get(0);
        assertThat(noteHit.get("id").asLong()).isEqualTo(noteId);
        assertThat(noteHit.get("type").asString()).isEqualTo("NOTE");
        assertThat(noteHit.get("targetUrl").asString()).isEqualTo("/notes?highlight=" + noteId);
        assertThat(noteHit.get("subtitle").asString()).isEqualTo("2026-06-10 · Private");
        assertPlainTextSnippet(noteHit.get("snippet").asString());
        assertValidHighlights(noteHit.get("title").asString(), noteHit.get("titleHighlights"), keyword, 1);
        assertValidHighlights(noteHit.get("snippet").asString(), noteHit.get("snippetHighlights"), keyword, 1);
    }

    // ---------------------------------------------------------------- TC-SRCH-002

    @Test
    @DisplayName("TC-SRCH-002 Type filter (types=TASK,NOTE) and inclusive date range (from, to) filter results accurately")
    void tcSrch002TypeFilterAndDateRangeFiltering() throws Exception {
        String keyword = "solstice";
        LocalDateTime apr01 = LocalDateTime.of(2026, 4, 1, 10, 0);
        LocalDateTime apr15Start = LocalDateTime.of(2026, 4, 15, 0, 0);
        LocalDateTime apr15End = LocalDateTime.of(2026, 4, 15, 23, 59, 59);
        LocalDateTime apr30 = LocalDateTime.of(2026, 4, 30, 14, 0);

        long taskEarly = insertTask(recruit1Id, recruit1Id, "Solstice task early", "Desc", apr01);
        long taskMid = insertTask(recruit1Id, recruit1Id, "Solstice task mid", "Desc", apr15Start);
        long taskLate = insertTask(recruit1Id, recruit1Id, "Solstice task late", "Desc", apr30);

        long issueMid = insertIssue(recruit1Id, manager1Id, "Solstice issue mid", "Desc", apr15End);
        long fbMid = insertFeedback(
                manager1Id, recruit1Id, "MANAGER_TO_RECRUIT", 4, "Solstice feedback mid", false, apr15End);

        long noteEarly = insertNote(recruit1Id, LocalDate.of(2026, 4, 1), "Solstice note early", "Body", false, apr01);
        long noteMid = insertNote(recruit1Id, LocalDate.of(2026, 4, 15), "Solstice note mid", "Body", false, apr15Start);
        long noteLate = insertNote(recruit1Id, LocalDate.of(2026, 4, 30), "Solstice note late", "Body", false, apr30);

        // Comma-separated types=TASK,NOTE omits ISSUE and FEEDBACK
        JsonNode typeFiltered = performSearch(
                recruit1Token,
                get(SEARCH_ENDPOINT).param("q", keyword).param("types", "TASK,NOTE"));
        assertThat(groupTypes(typeFiltered)).containsExactly("TASK", "NOTE");
        assertThat(groupIds(typeFiltered, "TASK")).containsExactlyInAnyOrder(taskEarly, taskMid, taskLate);
        assertThat(groupIds(typeFiltered, "NOTE")).containsExactlyInAnyOrder(noteEarly, noteMid, noteLate);
        assertThat(typeFiltered.get("totalMatches").asLong()).isEqualTo(6L);

        // Duplicate types are deduplicated preserving order
        JsonNode deduped = performSearch(
                recruit1Token,
                get(SEARCH_ENDPOINT).param("q", keyword).param("types", "TASK,TASK,NOTE"));
        assertThat(groupTypes(deduped)).containsExactly("TASK", "NOTE");

        // Inclusive single-day date range (from == to == 2026-04-15) across all four types
        JsonNode singleDay = performSearch(
                recruit1Token,
                get(SEARCH_ENDPOINT)
                        .param("q", keyword)
                        .param("from", "2026-04-15")
                        .param("to", "2026-04-15"));
        assertThat(singleDay.get("from").asString()).isEqualTo("2026-04-15");
        assertThat(singleDay.get("to").asString()).isEqualTo("2026-04-15");
        assertThat(groupIds(singleDay, "TASK")).containsExactly(taskMid);
        assertThat(groupIds(singleDay, "ISSUE")).containsExactly(issueMid);
        assertThat(groupIds(singleDay, "FEEDBACK")).containsExactly(fbMid);
        assertThat(groupIds(singleDay, "NOTE")).containsExactly(noteMid);
        assertThat(singleDay.get("totalMatches").asLong()).isEqualTo(4L);

        // Combined types=TASK,NOTE + from-only lower bound (from=2026-04-15)
        JsonNode fromOnly = performSearch(
                recruit1Token,
                get(SEARCH_ENDPOINT)
                        .param("q", keyword)
                        .param("types", "TASK,NOTE")
                        .param("from", "2026-04-15"));
        assertThat(groupTypes(fromOnly)).containsExactly("TASK", "NOTE");
        assertThat(groupIds(fromOnly, "TASK")).containsExactlyInAnyOrder(taskMid, taskLate);
        assertThat(groupIds(fromOnly, "NOTE")).containsExactlyInAnyOrder(noteMid, noteLate);

        // Combined types=TASK,NOTE + to-only upper bound (to=2026-04-15)
        JsonNode toOnly = performSearch(
                recruit1Token,
                get(SEARCH_ENDPOINT)
                        .param("q", keyword)
                        .param("types", "TASK,NOTE")
                        .param("to", "2026-04-15"));
        assertThat(groupIds(toOnly, "TASK")).containsExactlyInAnyOrder(taskEarly, taskMid);
        assertThat(groupIds(toOnly, "NOTE")).containsExactlyInAnyOrder(noteEarly, noteMid);
    }

    // ---------------------------------------------------------------- TC-SRCH-003

    @Test
    @DisplayName("TC-SRCH-003 Recruit scoping returns only own tasks, issues, feedback (incl. own anonymous), and own private/shared notes")
    void tcSrch003RecruitScopingOwnDataOnly() throws Exception {
        String keyword = "cobalt";
        LocalDateTime ts = LocalDateTime.of(2026, 6, 12, 11, 0);
        LocalDate noteDate = LocalDate.of(2026, 6, 12);

        // Recruit1's own records
        long ownTask = insertTask(recruit1Id, recruit1Id, "Cobalt own task", "Setup", ts);
        long ownIssue = insertIssue(recruit1Id, manager1Id, "Cobalt own issue", "Bug", ts);
        long ownFbFromManager = insertFeedback(
                manager1Id, recruit1Id, "MANAGER_TO_RECRUIT", 5, "Cobalt manager praise", false, ts);
        long ownFbToManager = insertFeedback(
                recruit1Id, manager1Id, "RECRUIT_TO_MANAGER", 4, "Cobalt recruit normal feedback", false, ts);
        long ownAnonFb = insertFeedback(
                recruit1Id, manager1Id, "RECRUIT_TO_MANAGER", 3, "Cobalt recruit anonymous feedback", true, ts);
        long ownPrivateNote = insertNote(recruit1Id, noteDate, "Cobalt private note", "Private", true, ts);
        long ownSharedNote = insertNote(recruit1Id, noteDate, "Cobalt shared note", "Shared", false, ts);

        // Peer recruit (same manager) & other recruit (different manager) & manager's own note
        long peerTask = insertTask(peerRecruitId, peerRecruitId, "Cobalt peer task", "Peer", ts);
        long otherTask = insertTask(recruit2Id, recruit2Id, "Cobalt other task", "Other", ts);
        long peerIssue = insertIssue(peerRecruitId, manager1Id, "Cobalt peer issue", "Peer", ts);
        long otherIssue = insertIssue(recruit2Id, manager2Id, "Cobalt other issue", "Other", ts);
        long peerFb = insertFeedback(
                manager1Id, peerRecruitId, "MANAGER_TO_RECRUIT", 5, "Cobalt peer feedback", false, ts);
        long peerAnonFb = insertFeedback(
                peerRecruitId, manager1Id, "RECRUIT_TO_MANAGER", 2, "Cobalt peer anon", true, ts);
        long otherFb = insertFeedback(
                manager2Id, recruit2Id, "MANAGER_TO_RECRUIT", 4, "Cobalt other feedback", false, ts);
        long peerSharedNote = insertNote(peerRecruitId, noteDate, "Cobalt peer shared", "Peer", false, ts);
        long peerPrivateNote = insertNote(peerRecruitId, noteDate, "Cobalt peer private", "Peer", true, ts);
        long managerSharedNote = insertNote(manager1Id, noteDate, "Cobalt manager shared", "Manager", false, ts);

        JsonNode res = performSearch(recruit1Token, get(SEARCH_ENDPOINT).param("q", keyword));

        assertThat(groupIds(res, "TASK")).containsExactly(ownTask).doesNotContain(peerTask, otherTask);
        assertThat(groupIds(res, "ISSUE")).containsExactly(ownIssue).doesNotContain(peerIssue, otherIssue);
        assertThat(groupIds(res, "FEEDBACK"))
                .containsExactlyInAnyOrder(ownFbFromManager, ownFbToManager, ownAnonFb)
                .doesNotContain(peerFb, peerAnonFb, otherFb);
        assertThat(groupIds(res, "NOTE"))
                .containsExactlyInAnyOrder(ownPrivateNote, ownSharedNote)
                .doesNotContain(peerSharedNote, peerPrivateNote, managerSharedNote);
        assertThat(res.get("totalMatches").asLong()).isEqualTo(7L);
    }

    // ---------------------------------------------------------------- TC-SRCH-004

    @Test
    @DisplayName("TC-SRCH-004 Manager scoping includes team tasks/issues/non-anonymous feedback/shared notes and excludes unassigned recruits, G9 private notes, and all anonymous feedback")
    void tcSrch004ManagerScopingTeamAndPrivacyBoundaries() throws Exception {
        String keyword = "meridian";
        LocalDateTime ts = LocalDateTime.of(2026, 6, 13, 14, 0);
        LocalDate noteDate = LocalDate.of(2026, 6, 13);

        // Team recruit1 records (assigned to manager1)
        long teamTask = insertTask(recruit1Id, recruit1Id, "Meridian team task", "Team work", ts);
        long teamIssue = insertIssue(recruit1Id, manager1Id, "Meridian team issue", "Team bug", ts);
        long teamIssueUnassigned = insertIssue(recruit1Id, null, "Meridian team unassigned issue", "Open", ts);
        long teamFbM2R = insertFeedback(
                manager1Id, recruit1Id, "MANAGER_TO_RECRUIT", 5, "Meridian feedback to recruit", false, ts);
        long teamFbR2M = insertFeedback(
                recruit1Id, manager1Id, "RECRUIT_TO_MANAGER", 4, "Meridian public recruit feedback", false, ts);
        long teamAnonFb = insertFeedback(
                recruit1Id, manager1Id, "RECRUIT_TO_MANAGER", 2, "Meridian anonymous recruit concern", true, ts);
        long teamSharedNote = insertNote(recruit1Id, noteDate, "Meridian team shared note", "Shared", false, ts);
        long teamPrivateNote = insertNote(recruit1Id, noteDate, "Meridian team private note", "G9 secret", true, ts);

        // Manager1's own notes
        long managerPrivateNote = insertNote(manager1Id, noteDate, "Meridian manager private", "Own private", true, ts);
        long managerSharedNote = insertNote(manager1Id, noteDate, "Meridian manager shared", "Own shared", false, ts);

        // Unassigned recruit records (no manager)
        long unassignedTask = insertTask(unassignedRecruitId, unassignedRecruitId, "Meridian unassigned task", "Desc", ts);
        long unassignedIssue = insertIssue(unassignedRecruitId, null, "Meridian unassigned issue", "Desc", ts);
        long unassignedSharedNote = insertNote(
                unassignedRecruitId, noteDate, "Meridian unassigned shared", "Shared", false, ts);
        long unassignedPrivateNote = insertNote(
                unassignedRecruitId, noteDate, "Meridian unassigned private", "Private", true, ts);

        // Other team (manager2 + recruit2) records, plus one cross-assigned issue to manager1
        long otherTeamTask = insertTask(recruit2Id, recruit2Id, "Meridian other team task", "Other", ts);
        long otherTeamIssue = insertIssue(recruit2Id, manager2Id, "Meridian other team issue", "Other", ts);
        long crossAssignedIssue = insertIssue(recruit2Id, manager1Id, "Meridian cross-assigned issue", "Cross", ts);
        long otherTeamFb = insertFeedback(
                manager2Id, recruit2Id, "MANAGER_TO_RECRUIT", 4, "Meridian other team feedback", false, ts);
        long otherTeamAnonFb = insertFeedback(
                recruit2Id, manager2Id, "RECRUIT_TO_MANAGER", 1, "Meridian other team anon", true, ts);
        long otherTeamSharedNote = insertNote(recruit2Id, noteDate, "Meridian other shared", "Other", false, ts);
        long otherTeamPrivateNote = insertNote(recruit2Id, noteDate, "Meridian other private", "Other", true, ts);

        JsonNode res = performSearch(manager1Token, get(SEARCH_ENDPOINT).param("q", keyword));

        assertThat(groupIds(res, "TASK"))
                .containsExactly(teamTask)
                .doesNotContain(unassignedTask, otherTeamTask);
        assertThat(groupIds(res, "ISSUE"))
                .containsExactlyInAnyOrder(teamIssue, teamIssueUnassigned, crossAssignedIssue)
                .doesNotContain(unassignedIssue, otherTeamIssue);
        assertThat(groupIds(res, "FEEDBACK"))
                .containsExactlyInAnyOrder(teamFbM2R, teamFbR2M)
                .doesNotContain(teamAnonFb, otherTeamFb, otherTeamAnonFb);
        assertThat(groupIds(res, "NOTE"))
                .containsExactlyInAnyOrder(teamSharedNote, managerPrivateNote, managerSharedNote)
                .doesNotContain(
                        teamPrivateNote,
                        unassignedSharedNote,
                        unassignedPrivateNote,
                        otherTeamSharedNote,
                        otherTeamPrivateNote);
    }

    // ---------------------------------------------------------------- TC-SRCH-005

    @Test
    @DisplayName("TC-SRCH-005 Admin scoping sees all tasks, issues, non-anonymous feedback, shared notes + own private notes, and excludes others' G9 private notes and all anonymous feedback")
    void tcSrch005AdminScopingAllNonAnonymousAndG9Privacy() throws Exception {
        String keyword = "obsidian";
        LocalDateTime ts = LocalDateTime.of(2026, 6, 14, 16, 0);
        LocalDate noteDate = LocalDate.of(2026, 6, 14);

        long task1 = insertTask(recruit1Id, recruit1Id, "Obsidian task team1", "Desc", ts);
        long task2 = insertTask(recruit2Id, recruit2Id, "Obsidian task team2", "Desc", ts);
        long taskUnassigned = insertTask(unassignedRecruitId, unassignedRecruitId, "Obsidian task unassigned", "Desc", ts);

        long issue1 = insertIssue(recruit1Id, manager1Id, "Obsidian issue team1", "Desc", ts);
        long issue2 = insertIssue(recruit2Id, manager2Id, "Obsidian issue team2", "Desc", ts);

        long fb1 = insertFeedback(manager1Id, recruit1Id, "MANAGER_TO_RECRUIT", 5, "Obsidian feedback 1", false, ts);
        long fb2 = insertFeedback(manager2Id, recruit2Id, "MANAGER_TO_RECRUIT", 4, "Obsidian feedback 2", false, ts);
        long anonFb1 = insertFeedback(recruit1Id, manager1Id, "RECRUIT_TO_MANAGER", 2, "Obsidian anon 1", true, ts);
        long anonFb2 = insertFeedback(recruit2Id, manager2Id, "RECRUIT_TO_MANAGER", 1, "Obsidian anon 2", true, ts);

        long recruit1SharedNote = insertNote(recruit1Id, noteDate, "Obsidian r1 shared", "Shared", false, ts);
        long recruit2SharedNote = insertNote(recruit2Id, noteDate, "Obsidian r2 shared", "Shared", false, ts);
        long manager1SharedNote = insertNote(manager1Id, noteDate, "Obsidian m1 shared", "Shared", false, ts);
        long adminPrivateNote = insertNote(adminId, noteDate, "Obsidian admin private", "Own private", true, ts);

        long recruit1PrivateNote = insertNote(recruit1Id, noteDate, "Obsidian r1 private", "G9 private", true, ts);
        long recruit2PrivateNote = insertNote(recruit2Id, noteDate, "Obsidian r2 private", "G9 private", true, ts);
        long manager1PrivateNote = insertNote(manager1Id, noteDate, "Obsidian m1 private", "G9 private", true, ts);

        JsonNode res = performSearch(adminToken, get(SEARCH_ENDPOINT).param("q", keyword));

        assertThat(groupIds(res, "TASK")).containsExactlyInAnyOrder(task1, task2, taskUnassigned);
        assertThat(groupIds(res, "ISSUE")).containsExactlyInAnyOrder(issue1, issue2);
        assertThat(groupIds(res, "FEEDBACK"))
                .containsExactlyInAnyOrder(fb1, fb2)
                .doesNotContain(anonFb1, anonFb2);
        assertThat(groupIds(res, "NOTE"))
                .containsExactlyInAnyOrder(recruit1SharedNote, recruit2SharedNote, manager1SharedNote, adminPrivateNote)
                .doesNotContain(recruit1PrivateNote, recruit2PrivateNote, manager1PrivateNote);
    }

    // ---------------------------------------------------------------- TC-SRCH-006

    @Test
    @DisplayName("TC-SRCH-006 SQL LIKE wildcards (%, _, \\) are escaped so literal searches do not match arbitrary rows")
    void tcSrch006WildcardEscapingLiteralPercentUnderscoreAndBackslash() throws Exception {
        LocalDateTime ts = LocalDateTime.of(2026, 6, 15, 10, 0);
        LocalDate noteDate = LocalDate.of(2026, 6, 15);

        // Percent (%) literal vs decoy
        long pctTaskLiteral = insertTask(recruit1Id, recruit1Id, "Metric 50% complete", "Literal percent", ts);
        long pctTaskDecoy = insertTask(recruit1Id, recruit1Id, "Metric 5000 complete", "Wildcard decoy", ts);

        // Underscore (_) literal vs decoy
        long underIssueLiteral = insertIssue(recruit1Id, manager1Id, "Check cfg_key_v1", "Literal underscore", ts);
        long underIssueDecoy = insertIssue(recruit1Id, manager1Id, "Check cfgXkeyYv1", "Wildcard decoy", ts);

        // Backslash (\) literal vs decoy
        long slashFbLiteral = insertFeedback(
                manager1Id, recruit1Id, "MANAGER_TO_RECRUIT", 5, "Inspect C:\\tools\\bin path", false, ts);
        long slashFbDecoy = insertFeedback(
                manager1Id, recruit1Id, "MANAGER_TO_RECRUIT", 5, "Inspect C:XtoolsYbin path", false, ts);

        // Combined % _ \ literal vs decoy
        long comboNoteLiteral = insertNote(
                recruit1Id, noteDate, "Escape 99%_\\tag check", "Literal combo", false, ts);
        long comboNoteDecoy = insertNote(
                recruit1Id, noteDate, "Escape 99ZZXtag check", "Decoy combo", false, ts);

        JsonNode pctRes = performSearch(
                recruit1Token, get(SEARCH_ENDPOINT).param("q", "50%").param("types", "TASK"));
        assertThat(groupIds(pctRes, "TASK")).containsExactly(pctTaskLiteral).doesNotContain(pctTaskDecoy);

        JsonNode underRes = performSearch(
                recruit1Token, get(SEARCH_ENDPOINT).param("q", "cfg_key_v1").param("types", "ISSUE"));
        assertThat(groupIds(underRes, "ISSUE")).containsExactly(underIssueLiteral).doesNotContain(underIssueDecoy);

        JsonNode slashRes = performSearch(
                recruit1Token, get(SEARCH_ENDPOINT).param("q", "C:\\tools\\bin").param("types", "FEEDBACK"));
        assertThat(groupIds(slashRes, "FEEDBACK")).containsExactly(slashFbLiteral).doesNotContain(slashFbDecoy);

        JsonNode comboRes = performSearch(
                recruit1Token, get(SEARCH_ENDPOINT).param("q", "99%_\\tag").param("types", "NOTE"));
        assertThat(groupIds(comboRes, "NOTE")).containsExactly(comboNoteLiteral).doesNotContain(comboNoteDecoy);
    }

    // ---------------------------------------------------------------- TC-SRCH-007

    @Test
    @DisplayName("TC-SRCH-007 Validation errors (q missing/<2/>100, from>to, invalid types, limitPerType out of 1..20) return 400 problem+json and unauthenticated returns 401")
    void tcSrch007ValidationErrorsReturn400ProblemJson() throws Exception {
        // Unauthenticated and malformed token -> 401 problem+json
        expectProblem(mockMvc.perform(get(SEARCH_ENDPOINT).param("q", "onboarding")), 401);
        expectProblem(
                mockMvc.perform(get(SEARCH_ENDPOINT)
                        .param("q", "onboarding")
                        .header(HttpHeaders.AUTHORIZATION, bearer("not-a-valid-jwt"))),
                401);

        // Missing q
        expectProblem(mockMvc.perform(authorized(get(SEARCH_ENDPOINT), recruit1Token)), 400)
                .andExpect(jsonPath("$.errors[0].field").value("q"));

        // Blank q
        expectProblem(mockMvc.perform(authorized(get(SEARCH_ENDPOINT).param("q", "   "), recruit1Token)), 400)
                .andExpect(jsonPath("$.errors[0].field").value("q"));

        // q < 2 chars (and trimmed < 2 chars)
        expectProblem(mockMvc.perform(authorized(get(SEARCH_ENDPOINT).param("q", "a"), recruit1Token)), 400)
                .andExpect(jsonPath("$.errors[0].field").value("q"));
        expectProblem(mockMvc.perform(authorized(get(SEARCH_ENDPOINT).param("q", " a "), recruit1Token)), 400)
                .andExpect(jsonPath("$.errors[0].field").value("q"));

        // q > 100 chars
        expectProblem(
                        mockMvc.perform(authorized(get(SEARCH_ENDPOINT).param("q", "x".repeat(101)), recruit1Token)),
                        400)
                .andExpect(jsonPath("$.errors[0].field").value("q"));

        // from > to
        expectProblem(
                        mockMvc.perform(authorized(
                                get(SEARCH_ENDPOINT)
                                        .param("q", "setup")
                                        .param("from", "2026-06-20")
                                        .param("to", "2026-06-10"),
                                recruit1Token)),
                        400)
                .andExpect(jsonPath("$.errors[0].field").value("from"));

        // Invalid date format
        expectProblem(
                mockMvc.perform(authorized(
                        get(SEARCH_ENDPOINT).param("q", "setup").param("from", "not-a-date"), recruit1Token)),
                400);

        // Invalid types enum
        expectProblem(
                mockMvc.perform(authorized(
                        get(SEARCH_ENDPOINT).param("q", "setup").param("types", "UNKNOWN_TYPE"), recruit1Token)),
                400);
        expectProblem(
                mockMvc.perform(authorized(
                        get(SEARCH_ENDPOINT).param("q", "setup").param("types", "TASK,BOGUS"), recruit1Token)),
                400);

        // limitPerType out of 1..20 (0, negative, 21)
        for (String badLimit : new String[] {"0", "-3", "21"}) {
            expectProblem(
                            mockMvc.perform(authorized(
                                    get(SEARCH_ENDPOINT).param("q", "setup").param("limitPerType", badLimit),
                                    recruit1Token)),
                            400)
                    .andExpect(jsonPath("$.errors[0].field").value("limitPerType"));
        }

        // Valid boundary values succeed (q length 2 and 100; limitPerType 1 and 20)
        mockMvc.perform(authorized(
                        get(SEARCH_ENDPOINT).param("q", "ab").param("limitPerType", "1"), recruit1Token))
                .andExpect(status().isOk());
        mockMvc.perform(authorized(
                        get(SEARCH_ENDPOINT).param("q", "x".repeat(100)).param("limitPerType", "20"), recruit1Token))
                .andExpect(status().isOk());
    }

    // ---------------------------------------------------------------- TC-SRCH-008

    @Test
    @DisplayName("TC-SRCH-008 limitPerType caps returned items per group while reporting accurate totalCount and totalMatches")
    void tcSrch008LimitPerTypeCapsItemsWhileReportingAccurateTotalCount() throws Exception {
        String keyword = "quartz";
        LocalDateTime baseTs = LocalDateTime.of(2026, 6, 1, 8, 0);
        LocalDate baseDate = LocalDate.of(2026, 6, 1);

        List<Long> taskIds = new ArrayList<>();
        for (int i = 1; i <= 7; i++) {
            taskIds.add(insertTask(
                    recruit1Id, recruit1Id, "Quartz task " + i, "Task body " + i, baseTs.plusHours(i)));
        }
        for (int i = 1; i <= 4; i++) {
            insertIssue(recruit1Id, manager1Id, "Quartz issue " + i, "Issue body " + i, baseTs.plusHours(i));
        }
        for (int i = 1; i <= 6; i++) {
            insertFeedback(
                    manager1Id,
                    recruit1Id,
                    "MANAGER_TO_RECRUIT",
                    5,
                    "Quartz feedback " + i,
                    false,
                    baseTs.plusHours(i));
        }
        for (int i = 1; i <= 3; i++) {
            insertNote(
                    recruit1Id,
                    baseDate.plusDays(i),
                    "Quartz note " + i,
                    "Note body " + i,
                    false,
                    baseTs.plusHours(i));
        }

        // limitPerType=2 caps every group to 2 items while preserving exact totalCount & totalMatches
        JsonNode limitedTo2 = performSearch(
                recruit1Token, get(SEARCH_ENDPOINT).param("q", keyword).param("limitPerType", "2"));
        assertThat(limitedTo2.get("totalMatches").asLong()).isEqualTo(20L);

        assertGroupCounts(limitedTo2, "TASK", 7L, 2);
        assertGroupCounts(limitedTo2, "ISSUE", 4L, 2);
        assertGroupCounts(limitedTo2, "FEEDBACK", 6L, 2);
        assertGroupCounts(limitedTo2, "NOTE", 3L, 2);
        // Most recent items come first (ORDER BY created_at DESC, id DESC)
        assertThat(groupIds(limitedTo2, "TASK"))
                .containsExactly(taskIds.get(6), taskIds.get(5));

        // Default limitPerType (omitted -> 5) caps groups > 5 and returns all items for groups <= 5
        JsonNode defaultLimit = performSearch(recruit1Token, get(SEARCH_ENDPOINT).param("q", keyword));
        assertThat(defaultLimit.get("totalMatches").asLong()).isEqualTo(20L);
        assertGroupCounts(defaultLimit, "TASK", 7L, 5);
        assertGroupCounts(defaultLimit, "ISSUE", 4L, 4);
        assertGroupCounts(defaultLimit, "FEEDBACK", 6L, 5);
        assertGroupCounts(defaultLimit, "NOTE", 3L, 3);

        // limitPerType=1 caps every group to 1 item while reporting exact totalCount
        JsonNode limitedTo1 = performSearch(
                recruit1Token, get(SEARCH_ENDPOINT).param("q", keyword).param("limitPerType", "1"));
        assertThat(limitedTo1.get("totalMatches").asLong()).isEqualTo(20L);
        assertGroupCounts(limitedTo1, "TASK", 7L, 1);
        assertGroupCounts(limitedTo1, "ISSUE", 4L, 1);
        assertGroupCounts(limitedTo1, "FEEDBACK", 6L, 1);
        assertGroupCounts(limitedTo1, "NOTE", 3L, 1);
    }

    // ---------------------------------------------------------------- Helpers

    private MockHttpServletRequestBuilder authorized(MockHttpServletRequestBuilder builder, String token) {
        return builder.header(HttpHeaders.AUTHORIZATION, bearer(token));
    }

    private JsonNode performSearch(String token, MockHttpServletRequestBuilder request) throws Exception {
        String body = mockMvc.perform(authorized(request, token))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andReturn()
                .getResponse()
                .getContentAsString();
        return read(body);
    }

    private ResultActions expectProblem(ResultActions actions, int expectedStatus) throws Exception {
        return actions.andExpect(status().is(expectedStatus))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(expectedStatus));
    }

    private static List<String> groupTypes(JsonNode response) {
        return response.get("groups").valueStream()
                .map(g -> g.get("type").asString())
                .toList();
    }

    private static JsonNode findGroup(JsonNode response, String type) {
        for (JsonNode group : response.get("groups")) {
            if (type.equals(group.get("type").asString())) {
                return group;
            }
        }
        throw new AssertionError("Group not found: " + type);
    }

    private static List<Long> groupIds(JsonNode response, String type) {
        return findGroup(response, type).get("items").valueStream()
                .map(n -> n.get("id").asLong())
                .toList();
    }

    private static void assertGroupCounts(
            JsonNode response, String type, long expectedTotalCount, int expectedItemCount) {
        JsonNode group = findGroup(response, type);
        assertThat(group.get("totalCount").asLong()).isEqualTo(expectedTotalCount);
        assertThat(group.get("items").size()).isEqualTo(expectedItemCount);
    }

    private static void assertPlainTextSnippet(String snippet) {
        assertThat(snippet).isNotBlank();
        assertThat(snippet).doesNotContain("<mark>").doesNotContain("</mark>").doesNotContain("<");
    }

    private static void assertValidHighlights(
            String text, JsonNode spans, String query, int expectedCount) {
        assertThat(spans.size()).isEqualTo(expectedCount);
        int prevEnd = 0;
        for (JsonNode span : spans) {
            int start = span.get("start").asInt();
            int end = span.get("end").asInt();
            assertThat(start).isGreaterThanOrEqualTo(prevEnd);
            assertThat(end).isGreaterThan(start).isLessThanOrEqualTo(text.length());
            assertThat(text.substring(start, end)).isEqualToIgnoringCase(query);
            prevEnd = end;
        }
    }

    private long userIdByEmail(String email) {
        Long id = jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
        assertThat(id).isNotNull();
        return id;
    }

    private long createUserAsAdmin(String email, String fullName, String role, Long managerId) throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("email", email);
        payload.put("fullName", fullName);
        payload.put("role", role);
        payload.put("temporaryPassword", DEV_PASSWORD);
        if (managerId != null) {
            payload.put("managerId", managerId);
        }
        String body = mockMvc.perform(post("/api/v1/users")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(payload)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        long id = read(body).get("id").asLong();
        createdUserIds.add(id);
        return id;
    }

    private long insertTask(long recruitId, long createdBy, String title, String description, LocalDateTime createdAt) {
        Timestamp ts = Timestamp.valueOf(createdAt);
        jdbcTemplate.update(
                "INSERT INTO tasks (recruit_id, created_by, title, description, category, status, created_at, updated_at)"
                        + " VALUES (?, ?, ?, ?, 'ACCESS_SETUP', 'TODO', ?, ?)",
                recruitId,
                createdBy,
                title,
                description,
                ts,
                ts);
        long id = jdbcTemplate.queryForObject("SELECT MAX(id) FROM tasks", Long.class);
        createdTaskIds.add(id);
        return id;
    }

    private long insertIssue(
            long reporterId, Long assigneeId, String title, String description, LocalDateTime createdAt) {
        Timestamp ts = Timestamp.valueOf(createdAt);
        jdbcTemplate.update(
                "INSERT INTO issues (reporter_id, assignee_id, title, description, priority, status, created_at, updated_at)"
                        + " VALUES (?, ?, ?, ?, 'HIGH', 'OPEN', ?, ?)",
                reporterId,
                assigneeId,
                title,
                description,
                ts,
                ts);
        long id = jdbcTemplate.queryForObject("SELECT MAX(id) FROM issues", Long.class);
        createdIssueIds.add(id);
        return id;
    }

    private long insertFeedback(
            long authorId,
            long recipientId,
            String direction,
            Integer rating,
            String body,
            boolean isAnonymous,
            LocalDateTime createdAt) {
        Timestamp ts = Timestamp.valueOf(createdAt);
        jdbcTemplate.update(
                "INSERT INTO feedback (author_id, recipient_id, direction, rating, body, is_anonymous, created_at)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?)",
                authorId,
                recipientId,
                direction,
                rating,
                body,
                isAnonymous,
                ts);
        long id = jdbcTemplate.queryForObject("SELECT MAX(id) FROM feedback", Long.class);
        createdFeedbackIds.add(id);
        return id;
    }

    private long insertNote(
            long authorId,
            LocalDate entryDate,
            String title,
            String body,
            boolean isPrivate,
            LocalDateTime createdAt) {
        Timestamp ts = Timestamp.valueOf(createdAt);
        jdbcTemplate.update(
                "INSERT INTO notes (author_id, entry_date, title, body, is_private, created_at, updated_at)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?)",
                authorId,
                Date.valueOf(entryDate),
                title,
                body,
                isPrivate,
                ts,
                ts);
        long id = jdbcTemplate.queryForObject("SELECT MAX(id) FROM notes", Long.class);
        createdNoteIds.add(id);
        return id;
    }

    private void deleteByIds(String table, List<Long> ids) {
        for (Long id : ids) {
            jdbcTemplate.update("DELETE FROM " + table + " WHERE id = ?", id);
        }
        ids.clear();
    }
}
