package com.codev.diary.tasks;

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
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.codev.diary.users.User;
import com.codev.diary.users.UserRepository;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;

@SpringBootTest
@AutoConfigureMockMvc
class TaskControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TaskRepository taskRepository;

    @Autowired
    private UserRepository userRepository;

    private String adminToken;
    private String managerToken;
    private String recruitToken;
    private String otherRecruitToken;
    private Long managerId;
    private Long recruitId;
    private Long otherRecruitId;

    @BeforeEach
    void setUp() throws Exception {
        taskRepository.deleteAll();
        adminToken = accessToken(mockMvc, ADMIN);
        managerToken = accessToken(mockMvc, MANAGER);
        recruitToken = accessToken(mockMvc, RECRUIT);

        User manager = userRepository.findByEmailIgnoreCase(MANAGER).orElseThrow();
        User recruit = userRepository.findByEmailIgnoreCase(RECRUIT).orElseThrow();
        managerId = manager.getId();
        recruitId = recruit.getId();

        JsonNode other = signup(mockMvc, uniqueEmail(), DEV_PASSWORD);
        otherRecruitToken = other.get("accessToken").asString();
        otherRecruitId = other.get("user").get("id").asLong();
    }

    @Test
    void allEndpointsRequireAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/tasks"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        mockMvc.perform(post("/api/v1/tasks").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/tasks/1")).andExpect(status().isUnauthorized());
        mockMvc.perform(put("/api/v1/tasks/1").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(patch("/api/v1/tasks/1/status").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/v1/tasks/1")).andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "GUEST")
    void unknownRoleIsForbidden() throws Exception {
        mockMvc.perform(get("/api/v1/tasks"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void recruitCreatesReadsUpdatesAndDeletesOwnTask() throws Exception {
        LocalDate tomorrow = LocalDate.now(ZoneOffset.UTC).plusDays(1);
        String createdBody = mockMvc.perform(post("/api/v1/tasks")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "title", "  Complete orientation  ",
                                "description", "Read the handbook",
                                "category", "ORIENTATION",
                                "dueDate", tomorrow.toString()))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.recruitId").value(recruitId))
                .andExpect(jsonPath("$.recruitName").value("Riley Recruit"))
                .andExpect(jsonPath("$.createdBy").value(recruitId))
                .andExpect(jsonPath("$.title").value("Complete orientation"))
                .andExpect(jsonPath("$.description").value("Read the handbook"))
                .andExpect(jsonPath("$.category").value("ORIENTATION"))
                .andExpect(jsonPath("$.status").value("TODO"))
                .andExpect(jsonPath("$.dueDate").value(tomorrow.toString()))
                .andExpect(jsonPath("$.overdue").value(false))
                .andExpect(jsonPath("$.completedAt").isEmpty())
                .andExpect(jsonPath("$.createdAt").isString())
                .andExpect(jsonPath("$.updatedAt").isString())
                .andReturn()
                .getResponse()
                .getContentAsString();
        long taskId = read(createdBody).get("id").asLong();

        mockMvc.perform(get("/api/v1/tasks/" + taskId).header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(taskId));

        mockMvc.perform(put("/api/v1/tasks/" + taskId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "title", "Complete orientation v2",
                                "description", "Updated notes",
                                "category", "TRAINING",
                                "dueDate", tomorrow.plusDays(2).toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Complete orientation v2"))
                .andExpect(jsonPath("$.category").value("TRAINING"));

        mockMvc.perform(delete("/api/v1/tasks/" + taskId).header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/tasks/" + taskId).header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void createEnforcesRoleAndRecruitScoping() throws Exception {
        // Recruit passing own id succeeds.
        mockMvc.perform(post("/api/v1/tasks")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("recruitId", recruitId, "title", "Self", "category", "OTHER"))))
                .andExpect(status().isCreated());

        // Recruit passing another recruit's id -> 404.
        mockMvc.perform(post("/api/v1/tasks")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("recruitId", otherRecruitId, "title", "Sneaky", "category", "OTHER"))))
                .andExpect(status().isNotFound());

        // Manager without recruitId -> 400.
        mockMvc.perform(post("/api/v1/tasks")
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "Missing recruit", "category", "TRAINING"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("recruitId"));

        // Manager for assigned recruit -> 201.
        mockMvc.perform(post("/api/v1/tasks")
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("recruitId", recruitId, "title", "Team task", "category", "ACCESS_SETUP"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.createdBy").value(managerId))
                .andExpect(jsonPath("$.recruitId").value(recruitId));

        // Manager for unassigned recruit -> 404.
        mockMvc.perform(post("/api/v1/tasks")
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("recruitId", otherRecruitId, "title", "Out of team", "category", "OTHER"))))
                .andExpect(status().isNotFound());

        // Manager for self (not a RECRUIT) -> 400.
        mockMvc.perform(post("/api/v1/tasks")
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("recruitId", managerId, "title", "Self manager", "category", "OTHER"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("recruitId"));

        // Admin for any recruit -> 201; Admin for non-recruit -> 400; Admin for unknown user -> 404.
        mockMvc.perform(post("/api/v1/tasks")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("recruitId", otherRecruitId, "title", "Admin task", "category", "PROJECT"))))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/api/v1/tasks")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("recruitId", managerId, "title", "Non-recruit", "category", "PROJECT"))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/tasks")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("recruitId", 999999L, "title", "Missing", "category", "PROJECT"))))
                .andExpect(status().isNotFound());
    }

    @Test
    void recruitCannotEditOrDeleteManagerCreatedTaskButCanChangeStatus() throws Exception {
        long managerTaskId = createTask(managerToken, recruitId, "Manager assigned", TaskCategory.MEETING, null);
        long otherTaskId = createTask(otherRecruitToken, null, "Other recruit task", TaskCategory.OTHER, null);

        // Recruit cannot PUT or DELETE manager-created task (403).
        mockMvc.perform(put("/api/v1/tasks/" + managerTaskId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "Hijack", "category", "MEETING"))))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        mockMvc.perform(delete("/api/v1/tasks/" + managerTaskId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isForbidden());

        // Recruit CAN change status on manager-created task (G15).
        mockMvc.perform(patch("/api/v1/tasks/" + managerTaskId + "/status")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("status", "IN_PROGRESS"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"));

        // Out-of-scope tasks return 404 for recruit and manager.
        mockMvc.perform(get("/api/v1/tasks/" + otherTaskId).header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/tasks/" + otherTaskId).header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/v1/tasks/" + otherTaskId).header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isNotFound());

        // Manager can edit and delete team task; Admin can edit and delete any task.
        mockMvc.perform(put("/api/v1/tasks/" + managerTaskId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "Manager updated", "category", "MEETING"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Manager updated"));
        mockMvc.perform(delete("/api/v1/tasks/" + managerTaskId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/v1/tasks/" + otherTaskId).header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isNoContent());
    }

    @Test
    void statusTransitionsEnforceG5AndManageCompletedAt() throws Exception {
        LocalDate yesterday = LocalDate.now(ZoneOffset.UTC).minusDays(1);
        long id = createTask(recruitToken, null, "Overdue task", TaskCategory.DOCUMENTATION, yesterday);

        // Invalid: TODO -> DONE (409).
        mockMvc.perform(patch("/api/v1/tasks/" + id + "/status")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("status", "DONE"))))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        // Valid: TODO -> BLOCKED -> IN_PROGRESS -> DONE (sets completedAt, clears overdue).
        mockMvc.perform(patch("/api/v1/tasks/" + id + "/status")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("status", "BLOCKED"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("BLOCKED"))
                .andExpect(jsonPath("$.overdue").value(true));

        mockMvc.perform(patch("/api/v1/tasks/" + id + "/status")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("status", "IN_PROGRESS"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"));

        mockMvc.perform(patch("/api/v1/tasks/" + id + "/status")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("status", "DONE"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DONE"))
                .andExpect(jsonPath("$.overdue").value(false))
                .andExpect(jsonPath("$.completedAt").isString());

        // Valid reopen: DONE -> IN_PROGRESS (clears completedAt, overdue becomes true again).
        mockMvc.perform(patch("/api/v1/tasks/" + id + "/status")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("status", "IN_PROGRESS"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.overdue").value(true))
                .andExpect(jsonPath("$.completedAt").isEmpty());
    }

    @Test
    void listSupportsScopingFiltersAndPagination() throws Exception {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        long overdueId = createTask(recruitToken, null, "Past due", TaskCategory.TRAINING, today.minusDays(2));
        long donePastId = createTask(recruitToken, null, "Done past", TaskCategory.TRAINING, today.minusDays(3));
        createTask(recruitToken, null, "Future doc", TaskCategory.DOCUMENTATION, today.plusDays(5));
        long otherId = createTask(otherRecruitToken, null, "Other recruit", TaskCategory.TRAINING, today.minusDays(1));

        // Mark donePastId as DONE.
        mockMvc.perform(patch("/api/v1/tasks/" + donePastId + "/status")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("status", "IN_PROGRESS"))))
                .andExpect(status().isOk());
        mockMvc.perform(patch("/api/v1/tasks/" + donePastId + "/status")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("status", "DONE"))))
                .andExpect(status().isOk());

        // Scope checks & default sort (dueDate ascending per US-TASK-03): recruit sees 3, manager sees 3, admin sees 4.
        mockMvc.perform(get("/api/v1/tasks").header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.items[0].id").value(donePastId))
                .andExpect(jsonPath("$.items[1].id").value(overdueId))
                .andExpect(jsonPath("$.items[*].id", not(hasItem((int) otherId))));
        mockMvc.perform(get("/api/v1/tasks").header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3));
        mockMvc.perform(get("/api/v1/tasks").header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(4));

        // Overdue=true returns only overdueId for recruit (donePastId is DONE, so not overdue).
        mockMvc.perform(get("/api/v1/tasks?overdue=true").header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(overdueId));

        // Overdue=false returns the other 2 tasks for recruit.
        mockMvc.perform(get("/api/v1/tasks?overdue=false").header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));

        // Filter by category, status, dueBefore, recruitId.
        mockMvc.perform(get("/api/v1/tasks?category=TRAINING&status=DONE&dueBefore=" + today)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(donePastId));

        mockMvc.perform(get("/api/v1/tasks?recruitId=" + otherRecruitId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(otherId));

        // Recruit filtering by another recruitId returns empty page (no leakage).
        mockMvc.perform(get("/api/v1/tasks?recruitId=" + otherRecruitId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        // Pagination and sorting.
        String pageBody = mockMvc.perform(get("/api/v1/tasks?page=0&size=2&sort=dueDate,asc")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(read(pageBody).get("items")).hasSize(2);
    }

    @Test
    void validationErrorsReturnProblemDetail() throws Exception {
        mockMvc.perform(post("/api/v1/tasks")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "   "))))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors[*].field", hasItem("title")))
                .andExpect(jsonPath("$.errors[*].field", hasItem("category")));

        mockMvc.perform(get("/api/v1/tasks?sort=bogusField,asc")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("sort"));
    }

    private long createTask(String token, Long targetRecruitId, String title, TaskCategory category, LocalDate dueDate)
            throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        if (targetRecruitId != null) {
            body.put("recruitId", targetRecruitId);
        }
        body.put("title", title);
        body.put("category", category.name());
        if (dueDate != null) {
            body.put("dueDate", dueDate.toString());
        }
        String response = mockMvc.perform(post("/api/v1/tasks")
                        .header(HttpHeaders.AUTHORIZATION, bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(body)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return read(response).get("id").asLong();
    }
}
