package com.codev.diary.notes;

import static com.codev.diary.support.AuthTestSupport.ADMIN;
import static com.codev.diary.support.AuthTestSupport.DEV_PASSWORD;
import static com.codev.diary.support.AuthTestSupport.MANAGER;
import static com.codev.diary.support.AuthTestSupport.RECRUIT;
import static com.codev.diary.support.AuthTestSupport.accessToken;
import static com.codev.diary.support.AuthTestSupport.bearer;
import static com.codev.diary.support.AuthTestSupport.json;
import static com.codev.diary.support.AuthTestSupport.login;
import static com.codev.diary.support.AuthTestSupport.read;
import static com.codev.diary.support.AuthTestSupport.signup;
import static com.codev.diary.support.AuthTestSupport.uniqueEmail;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.codev.diary.users.User;
import com.codev.diary.users.UserRepository;
import java.time.LocalDate;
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
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;

@SpringBootTest
@AutoConfigureMockMvc
class NoteApiTestSuite {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private NoteRepository noteRepository;

    @Autowired
    private UserRepository userRepository;

    private String adminToken;
    private String managerToken;
    private String recruitToken;
    private Long managerId;
    private Long recruitId;
    private final List<Long> createdUserIds = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        noteRepository.deleteAll();
        createdUserIds.clear();
        adminToken = accessToken(mockMvc, ADMIN);
        managerToken = accessToken(mockMvc, MANAGER);
        recruitToken = accessToken(mockMvc, RECRUIT);
        managerId = userRepository.findByEmailIgnoreCase(MANAGER).map(User::getId).orElseThrow();
        recruitId = userRepository.findByEmailIgnoreCase(RECRUIT).map(User::getId).orElseThrow();
    }

    @AfterEach
    void tearDown() {
        noteRepository.deleteAll();
        if (!createdUserIds.isEmpty()) {
            userRepository.deleteAllById(createdUserIds);
            createdUserIds.clear();
        }
    }

    @Test
    @DisplayName("TC-NOTE-001 Create note defaults to private=true and entryDate=today, trims title, and rejects body > 20000 chars")
    void tcNote001CreateDefaultsAndValidation() throws Exception {
        mockMvc.perform(post("/api/v1/notes")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "  Day 1 reflection  ", "body", "Completed dev setup"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.authorId").value(recruitId))
                .andExpect(jsonPath("$.authorName").value("Riley Recruit"))
                .andExpect(jsonPath("$.entryDate").value(LocalDate.now().toString()))
                .andExpect(jsonPath("$.title").value("Day 1 reflection"))
                .andExpect(jsonPath("$.body").value("Completed dev setup"))
                .andExpect(jsonPath("$.isPrivate").value(true))
                .andExpect(jsonPath("$.createdAt").isString())
                .andExpect(jsonPath("$.updatedAt").isString());

        // Exact 20,000-character body succeeds
        String maxBody = "x".repeat(20_000);
        mockMvc.perform(post("/api/v1/notes")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "Max boundary body", "body", maxBody))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.isPrivate").value(true))
                .andExpect(jsonPath("$.entryDate").value(LocalDate.now().toString()));

        // Body > 20,000 characters -> 400 problem+json
        String overlongBody = "x".repeat(20_001);
        mockMvc.perform(post("/api/v1/notes")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "Too long body", "body", overlongBody))))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors[*].field", hasItem("body")));

        // Blank title/body and overlong title (> 200 chars) -> 400 problem+json
        mockMvc.perform(post("/api/v1/notes")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "   ", "body", "   "))))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors[*].field", hasItem("title")))
                .andExpect(jsonPath("$.errors[*].field", hasItem("body")));

        mockMvc.perform(post("/api/v1/notes")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "t".repeat(201), "body", "Valid body"))))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors[*].field", hasItem("title")));
    }

    @Test
    @DisplayName("TC-NOTE-002 Shared recruit note is visible to assigned manager but not unrelated manager, another recruit, or admin")
    void tcNote002SharedRecruitNoteVisibility() throws Exception {
        JsonNode sharedRecruitNote =
                createNote(recruitToken, "2026-06-02", "Week 1 progress", "Finished onboarding checklist", false);
        long sharedNoteId = sharedRecruitNote.get("id").asLong();

        JsonNode managerSharedNote =
                createNote(managerToken, "2026-06-03", "Manager shared memo", "Team schedule", false);
        long managerSharedId = managerSharedNote.get("id").asLong();

        String unrelatedManagerToken = createManagerAndLogin();
        String otherRecruitToken = signupAndTrackUser();

        // Assigned manager sees recruit's shared note in list and by ID
        mockMvc.perform(get("/api/v1/notes").header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath(
                        "$.items[*].title", containsInAnyOrder("Week 1 progress", "Manager shared memo")));

        mockMvc.perform(get("/api/v1/notes/" + sharedNoteId).header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(sharedNoteId))
                .andExpect(jsonPath("$.authorId").value(recruitId))
                .andExpect(jsonPath("$.authorName").value("Riley Recruit"))
                .andExpect(jsonPath("$.isPrivate").value(false));

        // Unrelated manager cannot see recruit's shared note in list or by ID
        mockMvc.perform(get("/api/v1/notes").header(HttpHeaders.AUTHORIZATION, bearer(unrelatedManagerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        mockMvc.perform(get("/api/v1/notes/" + sharedNoteId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(unrelatedManagerToken)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        // Another recruit cannot see recruit's shared note in list or by ID
        mockMvc.perform(get("/api/v1/notes").header(HttpHeaders.AUTHORIZATION, bearer(otherRecruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        mockMvc.perform(get("/api/v1/notes/" + sharedNoteId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(otherRecruitToken)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        // Admin cannot see recruit's shared note (G9: admin sees only own notes)
        mockMvc.perform(get("/api/v1/notes").header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        mockMvc.perform(get("/api/v1/notes/" + sharedNoteId).header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        // Recruit cannot read manager's shared note
        mockMvc.perform(get("/api/v1/notes/" + managerSharedId).header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    @DisplayName("TC-NOTE-003 Strict G9 privacy: private note returns 404 to manager and admin and never appears in their lists")
    void tcNote003StrictG9PrivacyForManagerAndAdmin() throws Exception {
        JsonNode recruitPrivate = createNote(
                recruitToken, "2026-06-01", "Private diary", "Confidential keyword-g9-recruit", true);
        JsonNode recruitShared = createNote(
                recruitToken, "2026-06-02", "Shared update", "Visible to assigned manager", false);
        JsonNode managerPrivate = createNote(
                managerToken, "2026-06-03", "Manager private", "Confidential keyword-g9-manager", true);
        JsonNode adminPrivate = createNote(
                adminToken, "2026-06-04", "Admin private", "Admin own note", true);

        long recruitPrivateId = recruitPrivate.get("id").asLong();
        long recruitSharedId = recruitShared.get("id").asLong();
        long managerPrivateId = managerPrivate.get("id").asLong();
        long adminPrivateId = adminPrivate.get("id").asLong();

        // Author can read own private note
        mockMvc.perform(get("/api/v1/notes/" + recruitPrivateId).header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Private diary"))
                .andExpect(jsonPath("$.isPrivate").value(true));

        // Assigned manager gets 404 on recruit's private note and never sees it in list or search
        mockMvc.perform(get("/api/v1/notes/" + recruitPrivateId).header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        mockMvc.perform(get("/api/v1/notes").header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.items[*].title", containsInAnyOrder("Manager private", "Shared update")));

        mockMvc.perform(get("/api/v1/notes")
                        .param("authorId", String.valueOf(recruitId))
                        .param("q", "keyword-g9-recruit")
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        // Admin gets 404 on recruit's and manager's private notes and never sees them in list or search
        mockMvc.perform(get("/api/v1/notes/" + recruitPrivateId).header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        mockMvc.perform(get("/api/v1/notes/" + managerPrivateId).header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        mockMvc.perform(get("/api/v1/notes").header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(adminPrivateId));

        mockMvc.perform(get("/api/v1/notes")
                        .param("q", "keyword-g9")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        // Flipping a shared note to private immediately revokes manager access
        mockMvc.perform(put("/api/v1/notes/" + recruitSharedId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "title", "Now private",
                                "body", "Revoked sharing",
                                "isPrivate", true))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isPrivate").value(true));

        mockMvc.perform(get("/api/v1/notes/" + recruitSharedId).header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        mockMvc.perform(get("/api/v1/notes")
                        .param("authorId", String.valueOf(recruitId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    @DisplayName("TC-NOTE-004 Author-only PUT and DELETE return 404 for manager, admin, and other recruits")
    void tcNote004AuthorOnlyUpdateAndDelete() throws Exception {
        JsonNode sharedNote = createNote(recruitToken, "2026-06-05", "Original shared", "Original body", false);
        JsonNode privateNote = createNote(recruitToken, "2026-06-06", "Original private", "Secret body", true);
        long sharedId = sharedNote.get("id").asLong();
        long privateId = privateNote.get("id").asLong();

        String otherRecruitToken = signupAndTrackUser();
        Map<String, Object> tamperPayload = Map.of("title", "Tampered", "body", "Tampered body", "isPrivate", false);

        // Non-authors (assigned manager, admin, another recruit) cannot PUT or DELETE shared or private notes
        for (String nonAuthorToken : new String[] {managerToken, adminToken, otherRecruitToken}) {
            for (long targetId : new long[] {sharedId, privateId}) {
                mockMvc.perform(put("/api/v1/notes/" + targetId)
                                .header(HttpHeaders.AUTHORIZATION, bearer(nonAuthorToken))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(json(tamperPayload)))
                        .andExpect(status().isNotFound())
                        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

                mockMvc.perform(delete("/api/v1/notes/" + targetId)
                                .header(HttpHeaders.AUTHORIZATION, bearer(nonAuthorToken)))
                        .andExpect(status().isNotFound())
                        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
            }
        }

        // Verify original note was not modified by unauthorized calls
        Note persisted = noteRepository.findById(sharedId).orElseThrow();
        assertThat(persisted.getTitle()).isEqualTo("Original shared");
        assertThat(persisted.getBody()).isEqualTo("Original body");

        // Author update omitting optional entryDate & isPrivate preserves them
        mockMvc.perform(put("/api/v1/notes/" + sharedId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "  Refined title  ", "body", "Refined body"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entryDate").value("2026-06-05"))
                .andExpect(jsonPath("$.title").value("Refined title"))
                .andExpect(jsonPath("$.body").value("Refined body"))
                .andExpect(jsonPath("$.isPrivate").value(false));

        // Author update with explicit entryDate & isPrivate updates all fields
        mockMvc.perform(put("/api/v1/notes/" + sharedId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "entryDate", "2026-06-08",
                                "title", "Final title",
                                "body", "Final body",
                                "isPrivate", true))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entryDate").value("2026-06-08"))
                .andExpect(jsonPath("$.title").value("Final title"))
                .andExpect(jsonPath("$.isPrivate").value(true));

        // Author update rejects body > 20,000 chars -> 400
        mockMvc.perform(put("/api/v1/notes/" + sharedId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "Valid", "body", "z".repeat(20_001)))))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors[*].field", hasItem("body")));

        // Author deletes own note -> 204, then GET/PUT/DELETE return 404
        mockMvc.perform(delete("/api/v1/notes/" + sharedId).header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isNoContent());

        assertThat(noteRepository.findById(sharedId)).isEmpty();

        mockMvc.perform(get("/api/v1/notes/" + sharedId).header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/v1/notes/" + sharedId).header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("TC-NOTE-005 List filters by search query (q), date range (from/to), and authorId with validation")
    void tcNote005SearchDateRangeAndAuthorIdFilters() throws Exception {
        createNote(recruitToken, "2026-06-01", "Kickoff meeting", "Met engineering leads", false);
        createNote(recruitToken, "2026-06-05", "Architecture deep dive", "Studied Spring_Boot 100% \\docs", false);
        createNote(recruitToken, "2026-06-10", "Private retrospective", "Personal milestone thoughts", true);
        createNote(managerToken, "2026-06-06", "Manager 1:1 prep", "Reviewing engineering goals", true);

        // Case-insensitive search on title
        mockMvc.perform(get("/api/v1/notes")
                        .param("q", "KICKOFF")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].title").value("Kickoff meeting"));

        // Case-insensitive search on CLOB body with literal LIKE wildcards (%, _, \)
        mockMvc.perform(get("/api/v1/notes")
                        .param("q", "spring_boot 100% \\docs")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].title").value("Architecture deep dive"));

        // Blank search query is ignored
        mockMvc.perform(get("/api/v1/notes")
                        .param("q", "   ")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3));

        // Inclusive date range filters: from only, to only, and from + to
        mockMvc.perform(get("/api/v1/notes")
                        .param("from", "2026-06-05")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.items[0].entryDate").value("2026-06-10"))
                .andExpect(jsonPath("$.items[1].entryDate").value("2026-06-05"));

        mockMvc.perform(get("/api/v1/notes")
                        .param("to", "2026-06-05")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.items[0].entryDate").value("2026-06-05"))
                .andExpect(jsonPath("$.items[1].entryDate").value("2026-06-01"));

        mockMvc.perform(get("/api/v1/notes")
                        .param("from", "2026-06-05")
                        .param("to", "2026-06-05")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].title").value("Architecture deep dive"));

        // Invalid date range (from > to) -> 400 problem+json
        mockMvc.perform(get("/api/v1/notes")
                        .param("from", "2026-06-10")
                        .param("to", "2026-06-01")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors[*].field", hasItem("from")));

        // authorId filter for manager: recruitId returns only recruit's shared notes; managerId returns own notes
        mockMvc.perform(get("/api/v1/notes")
                        .param("authorId", String.valueOf(recruitId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.items[*].title", containsInAnyOrder("Kickoff meeting", "Architecture deep dive")));

        mockMvc.perform(get("/api/v1/notes")
                        .param("authorId", String.valueOf(managerId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].title").value("Manager 1:1 prep"));

        // Combined authorId + from + to + q
        mockMvc.perform(get("/api/v1/notes")
                        .param("authorId", String.valueOf(recruitId))
                        .param("from", "2026-06-01")
                        .param("to", "2026-06-06")
                        .param("q", "engineering")
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].title").value("Kickoff meeting"));

        // Admin filtering by recruitId gets empty page; recruit filtering by managerId gets empty page
        mockMvc.perform(get("/api/v1/notes")
                        .param("authorId", String.valueOf(recruitId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        mockMvc.perform(get("/api/v1/notes")
                        .param("authorId", String.valueOf(managerId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    @DisplayName("TC-NOTE-006 List supports pagination, sorting with deterministic id tie-breaker, and rejects invalid sort or unauthenticated access")
    void tcNote006PagingSortingAndAuthentication() throws Exception {
        JsonNode first = createNote(recruitToken, "2026-07-01", "Beta note", "Body 1", true);
        JsonNode second = createNote(recruitToken, "2026-07-01", "Alpha note", "Body 2", true);
        JsonNode third = createNote(recruitToken, "2026-07-01", "Gamma note", "Body 3", true);

        // Default sort (entryDate,DESC + id,DESC tie-breaker) across pages
        mockMvc.perform(get("/api/v1/notes")
                        .param("page", "0")
                        .param("size", "2")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.items[0].id").value(third.get("id").asLong()))
                .andExpect(jsonPath("$.items[1].id").value(second.get("id").asLong()));

        mockMvc.perform(get("/api/v1/notes")
                        .param("page", "1")
                        .param("size", "2")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].id").value(first.get("id").asLong()));

        // Explicit ascending title sort
        mockMvc.perform(get("/api/v1/notes")
                        .param("sort", "title,asc")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].title").value("Alpha note"))
                .andExpect(jsonPath("$.items[1].title").value("Beta note"))
                .andExpect(jsonPath("$.items[2].title").value("Gamma note"));

        // Unsupported sort field -> 400 problem+json
        mockMvc.perform(get("/api/v1/notes")
                        .param("sort", "authorId,asc")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors[*].field", hasItem("sort")));

        // Unauthenticated requests to all note endpoints -> 401 problem+json
        mockMvc.perform(get("/api/v1/notes"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        mockMvc.perform(post("/api/v1/notes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "T", "body", "B"))))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        mockMvc.perform(get("/api/v1/notes/" + first.get("id").asLong()))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        mockMvc.perform(put("/api/v1/notes/" + first.get("id").asLong())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "T", "body", "B"))))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        mockMvc.perform(delete("/api/v1/notes/" + first.get("id").asLong()))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    private JsonNode createNote(String token, String entryDate, String title, String body, boolean isPrivate)
            throws Exception {
        String response = mockMvc.perform(post("/api/v1/notes")
                        .header(HttpHeaders.AUTHORIZATION, bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "entryDate", entryDate,
                                "title", title,
                                "body", body,
                                "isPrivate", isPrivate))))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return read(response);
    }

    private String createManagerAndLogin() throws Exception {
        String email = uniqueEmail();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("email", email);
        payload.put("fullName", "Unrelated Manager");
        payload.put("role", "MANAGER");
        payload.put("temporaryPassword", DEV_PASSWORD);

        String createdBody = mockMvc.perform(post("/api/v1/users")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(payload)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        createdUserIds.add(read(createdBody).get("id").asLong());

        return login(mockMvc, email, DEV_PASSWORD).get("accessToken").asString();
    }

    private String signupAndTrackUser() throws Exception {
        JsonNode auth = signup(mockMvc, uniqueEmail(), DEV_PASSWORD);
        createdUserIds.add(auth.get("user").get("id").asLong());
        return auth.get("accessToken").asString();
    }
}
