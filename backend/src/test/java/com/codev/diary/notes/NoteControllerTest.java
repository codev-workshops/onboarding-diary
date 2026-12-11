package com.codev.diary.notes;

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
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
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
class NoteControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private NoteRepository noteRepository;

    @Autowired
    private UserRepository userRepository;

    private String adminToken;
    private String managerToken;
    private String recruitToken;
    private Long adminId;
    private Long managerId;
    private Long recruitId;

    @BeforeEach
    void setUp() throws Exception {
        noteRepository.deleteAll();
        adminToken = accessToken(mockMvc, ADMIN);
        managerToken = accessToken(mockMvc, MANAGER);
        recruitToken = accessToken(mockMvc, RECRUIT);
        adminId = userRepository.findByEmailIgnoreCase(ADMIN).map(User::getId).orElseThrow();
        managerId = userRepository.findByEmailIgnoreCase(MANAGER).map(User::getId).orElseThrow();
        recruitId = userRepository.findByEmailIgnoreCase(RECRUIT).map(User::getId).orElseThrow();
    }

    @Test
    void unauthenticatedRequestsReturn401ProblemDetail() throws Exception {
        mockMvc.perform(get("/api/v1/notes"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        mockMvc.perform(post("/api/v1/notes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "T", "body", "B"))))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        mockMvc.perform(get("/api/v1/notes/1"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        mockMvc.perform(put("/api/v1/notes/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "T", "body", "B"))))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        mockMvc.perform(delete("/api/v1/notes/1"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void createAppliesDefaultEntryDateAndPrivateTrue() throws Exception {
        mockMvc.perform(post("/api/v1/notes")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "First day", "body", "Set up my workstation"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.authorId").value(recruitId))
                .andExpect(jsonPath("$.authorName").value("Riley Recruit"))
                .andExpect(jsonPath("$.entryDate").value(LocalDate.now().toString()))
                .andExpect(jsonPath("$.title").value("First day"))
                .andExpect(jsonPath("$.body").value("Set up my workstation"))
                .andExpect(jsonPath("$.isPrivate").value(true))
                .andExpect(jsonPath("$.createdAt").isString())
                .andExpect(jsonPath("$.updatedAt").isString());
    }

    @Test
    void createRejectsInvalidInputWith400ProblemDetail() throws Exception {
        mockMvc.perform(post("/api/v1/notes")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "   ", "body", ""))))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors[*].field", hasItem("title")))
                .andExpect(jsonPath("$.errors[*].field", hasItem("body")));

        String overlongBody = "a".repeat(20001);
        mockMvc.perform(post("/api/v1/notes")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "Valid", "body", overlongBody))))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors[*].field", hasItem("body")));
    }

    @Test
    void privacyRuleG9EnforcedAcrossListAndGetForAllRoles() throws Exception {
        JsonNode recruitPrivate = createNote(recruitToken, "2026-06-01", "Recruit private", "Secret reflection", true);
        JsonNode recruitShared = createNote(recruitToken, "2026-06-02", "Recruit shared", "Team update", false);
        JsonNode managerPrivate = createNote(managerToken, "2026-06-03", "Manager private", "1:1 prep", true);
        JsonNode managerShared = createNote(managerToken, "2026-06-04", "Manager shared", "Roadmap notes", false);
        JsonNode adminPrivate = createNote(adminToken, "2026-06-05", "Admin private", "Admin diary", true);

        JsonNode otherRecruitAuth = signup(mockMvc, uniqueEmail(), DEV_PASSWORD);
        String otherRecruitToken = otherRecruitAuth.get("accessToken").asString();
        JsonNode otherRecruitShared =
                createNote(otherRecruitToken, "2026-06-06", "Other recruit shared", "Unassigned recruit", false);

        // Recruit sees ONLY own notes (private + shared)
        mockMvc.perform(get("/api/v1/notes").header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath(
                        "$.items[*].title", containsInAnyOrder("Recruit private", "Recruit shared")));

        // Manager sees own notes (private + shared) + assigned recruit's SHARED notes ONLY
        mockMvc.perform(get("/api/v1/notes").header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath(
                        "$.items[*].title",
                        containsInAnyOrder("Manager private", "Manager shared", "Recruit shared")));

        // Admin sees ONLY own notes — NEVER another user's private or shared notes (G9)
        mockMvc.perform(get("/api/v1/notes").header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].title").value("Admin private"));

        // Direct GET checks (TC-SEC-107)
        long recruitPrivateId = recruitPrivate.get("id").asLong();
        long recruitSharedId = recruitShared.get("id").asLong();
        long managerPrivateId = managerPrivate.get("id").asLong();
        long managerSharedId = managerShared.get("id").asLong();
        long adminPrivateId = adminPrivate.get("id").asLong();
        long otherRecruitSharedId = otherRecruitShared.get("id").asLong();

        // Author can read own private and shared notes
        mockMvc.perform(get("/api/v1/notes/" + recruitPrivateId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Recruit private"));

        // Manager can read assigned recruit's shared note, NOT private note
        mockMvc.perform(get("/api/v1/notes/" + recruitSharedId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authorName").value("Riley Recruit"));

        mockMvc.perform(get("/api/v1/notes/" + recruitPrivateId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        // Manager cannot read unassigned recruit's shared note or admin's note
        mockMvc.perform(get("/api/v1/notes/" + otherRecruitSharedId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/notes/" + adminPrivateId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isNotFound());

        // Admin can NEVER read another user's private or shared note
        mockMvc.perform(get("/api/v1/notes/" + recruitPrivateId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        mockMvc.perform(get("/api/v1/notes/" + recruitSharedId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/notes/" + managerPrivateId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isNotFound());

        // Recruit cannot read manager's shared note or another recruit's shared note
        mockMvc.perform(get("/api/v1/notes/" + managerSharedId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/notes/" + otherRecruitSharedId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isNotFound());
    }

    @Test
    void listSupportsAuthorDateSearchAndPaginationFilters() throws Exception {
        createNote(recruitToken, "2026-06-01", "Onboarding kickoff", "Met the engineering team", false);
        createNote(recruitToken, "2026-06-05", "Architecture review", "Studied Spring_Boot 100% coverage", false);
        createNote(recruitToken, "2026-06-10", "Private journal", "Personal milestone thoughts", true);
        createNote(managerToken, "2026-06-06", "Manager memo", "Onboarding checklist review", true);

        // Manager filters by recruit authorId -> sees only recruit's shared notes (not private)
        mockMvc.perform(get("/api/v1/notes")
                        .param("authorId", String.valueOf(recruitId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.items[0].entryDate").value("2026-06-05"))
                .andExpect(jsonPath("$.items[1].entryDate").value("2026-06-01"));

        // Admin filtering by recruit authorId -> empty (privacy preserved)
        mockMvc.perform(get("/api/v1/notes")
                        .param("authorId", String.valueOf(recruitId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        // Date range filter (inclusive)
        mockMvc.perform(get("/api/v1/notes")
                        .param("from", "2026-06-05")
                        .param("to", "2026-06-10")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.items[0].title").value("Private journal"))
                .andExpect(jsonPath("$.items[1].title").value("Architecture review"));

        // Search q matches title (case-insensitive)
        mockMvc.perform(get("/api/v1/notes")
                        .param("q", "KICKOFF")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].title").value("Onboarding kickoff"));

        // Search q matches CLOB body (case-insensitive) with literal wildcard chars
        mockMvc.perform(get("/api/v1/notes")
                        .param("q", "spring_boot 100%")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].title").value("Architecture review"));

        // Pagination and ascending sort
        mockMvc.perform(get("/api/v1/notes")
                        .param("page", "0")
                        .param("size", "2")
                        .param("sort", "entryDate,asc")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.items[0].entryDate").value("2026-06-01"))
                .andExpect(jsonPath("$.items[1].entryDate").value("2026-06-05"));

        // Invalid date range -> 400
        mockMvc.perform(get("/api/v1/notes")
                        .param("from", "2026-06-10")
                        .param("to", "2026-06-01")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        // Invalid sort property -> 400
        mockMvc.perform(get("/api/v1/notes")
                        .param("sort", "nonexistent,asc")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void listUsesDeterministicIdTieBreakerAcrossPagesWhenEntryDatesMatch() throws Exception {
        JsonNode first = createNote(recruitToken, "2026-07-01", "Note 1", "Body 1", true);
        JsonNode second = createNote(recruitToken, "2026-07-01", "Note 2", "Body 2", true);
        JsonNode third = createNote(recruitToken, "2026-07-01", "Note 3", "Body 3", true);

        mockMvc.perform(get("/api/v1/notes")
                        .param("page", "0")
                        .param("size", "2")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.items[0].id").value(third.get("id").asLong()))
                .andExpect(jsonPath("$.items[1].id").value(second.get("id").asLong()));

        mockMvc.perform(get("/api/v1/notes")
                        .param("page", "1")
                        .param("size", "2")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].id").value(first.get("id").asLong()));
    }

    @Test
    void updateAndDeleteAreAuthorOnlyAndReturn404ForNonAuthors() throws Exception {
        JsonNode created = createNote(recruitToken, "2026-06-01", "Initial", "Body v1", false);
        long noteId = created.get("id").asLong();

        // Manager and Admin cannot edit recruit's shared note -> 404
        Map<String, Object> tamperPayload = Map.of("title", "Edited", "body", "Tampered", "isPrivate", false);
        mockMvc.perform(put("/api/v1/notes/" + noteId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(tamperPayload)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        mockMvc.perform(put("/api/v1/notes/" + noteId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(tamperPayload)))
                .andExpect(status().isNotFound());

        // Manager and Admin cannot delete recruit's shared note -> 404
        mockMvc.perform(delete("/api/v1/notes/" + noteId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/v1/notes/" + noteId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isNotFound());

        // Author updates note and makes it private
        mockMvc.perform(put("/api/v1/notes/" + noteId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "entryDate", "2026-06-02",
                                "title", "Updated title",
                                "body", "Body v2",
                                "isPrivate", true))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entryDate").value("2026-06-02"))
                .andExpect(jsonPath("$.title").value("Updated title"))
                .andExpect(jsonPath("$.body").value("Body v2"))
                .andExpect(jsonPath("$.isPrivate").value(true));

        // Now manager can no longer read it
        mockMvc.perform(get("/api/v1/notes/" + noteId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isNotFound());

        // Author deletes note -> 204
        mockMvc.perform(delete("/api/v1/notes/" + noteId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isNoContent());

        assertThat(noteRepository.findById(noteId)).isEmpty();

        // Subsequent GET -> 404
        mockMvc.perform(get("/api/v1/notes/" + noteId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isNotFound());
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
}
