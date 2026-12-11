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
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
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
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;

@SpringBootTest
@AutoConfigureMockMvc
class TaskApiTestSuite {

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
    private Long adminId;
    private Long managerId;
    private Long recruitId;
    private Long otherRecruitId;

    @BeforeEach
    void setUp() throws Exception {
        taskRepository.deleteAll();
        adminToken = accessToken(mockMvc, ADMIN);
        managerToken = accessToken(mockMvc, MANAGER);
        recruitToken = accessToken(mockMvc, RECRUIT);

        User admin = userRepository.findByEmailIgnoreCase(ADMIN).orElseThrow();
        User manager = userRepository.findByEmailIgnoreCase(MANAGER).orElseThrow();
        User recruit = userRepository.findByEmailIgnoreCase(RECRUIT).orElseThrow();
        adminId = admin.getId();
        managerId = manager.getId();
        recruitId = recruit.getId();

        JsonNode other = signup(mockMvc, uniqueEmail(), DEV_PASSWORD);
        otherRecruitToken = other.get("accessToken").asString();
        otherRecruitId = other.get("user").get("id").asLong();
    }

    @AfterEach
    void tearDown() {
        taskRepository.deleteAll();
        if (otherRecruitId != null) {
            userRepository.deleteById(otherRecruitId);
        }
    }

    @Test
    @DisplayName("TC-TASK-001 Recruit creates own task with omitted or self recruitId")
    void recruitCreatesOwnTask() throws Exception {
        LocalDate dueDate = LocalDate.now(ZoneOffset.UTC).plusDays(3);

        mockMvc.perform(post("/api/v1/tasks")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "title", "  Complete orientation checklist  ",
                                "description", "Review engineering handbook",
                                "category", "ORIENTATION",
                                "dueDate", dueDate.toString()))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.recruitId").value(recruitId))
                .andExpect(jsonPath("$.recruitName").value("Riley Recruit"))
                .andExpect(jsonPath("$.createdBy").value(recruitId))
                .andExpect(jsonPath("$.title").value("Complete orientation checklist"))
                .andExpect(jsonPath("$.description").value("Review engineering handbook"))
                .andExpect(jsonPath("$.category").value("ORIENTATION"))
                .andExpect(jsonPath("$.status").value("TODO"))
                .andExpect(jsonPath("$.dueDate").value(dueDate.toString()))
                .andExpect(jsonPath("$.overdue").value(false))
                .andExpect(jsonPath("$.completedAt").isEmpty())
                .andExpect(jsonPath("$.createdAt").isString())
                .andExpect(jsonPath("$.updatedAt").isString());

        mockMvc.perform(post("/api/v1/tasks")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "recruitId", recruitId,
                                "title", "Self-targeted task",
                                "category", "OTHER"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.recruitId").value(recruitId))
                .andExpect(jsonPath("$.createdBy").value(recruitId))
                .andExpect(jsonPath("$.status").value("TODO"))
                .andExpect(jsonPath("$.dueDate").isEmpty())
                .andExpect(jsonPath("$.overdue").value(false));
    }

    @Test
    @DisplayName("TC-TASK-002 Manager creates task for assigned recruit and rejects missing or non-recruit target")
    void managerCreatesTaskForTeamRecruit() throws Exception {
        LocalDate dueDate = LocalDate.now(ZoneOffset.UTC).plusDays(2);

        mockMvc.perform(post("/api/v1/tasks")
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "recruitId", recruitId,
                                "title", "Set up VPN and SSH keys",
                                "description", "Follow IT access guide",
                                "category", "ACCESS_SETUP",
                                "dueDate", dueDate.toString()))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.recruitId").value(recruitId))
                .andExpect(jsonPath("$.recruitName").value("Riley Recruit"))
                .andExpect(jsonPath("$.createdBy").value(managerId))
                .andExpect(jsonPath("$.category").value("ACCESS_SETUP"))
                .andExpect(jsonPath("$.status").value("TODO"));

        mockMvc.perform(post("/api/v1/tasks")
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "Missing recruitId", "category", "TRAINING"))))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors[*].field", hasItem("recruitId")));

        mockMvc.perform(post("/api/v1/tasks")
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "recruitId", managerId,
                                "title", "Assign to manager",
                                "category", "MEETING"))))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors[*].field", hasItem("recruitId")));
    }

    @Test
    @DisplayName("TC-TASK-003 Admin creates task for any recruit and out-of-scope recruitId returns 404")
    void adminCreatesTaskAndOutOfScopeRecruitReturns404() throws Exception {
        mockMvc.perform(post("/api/v1/tasks")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "recruitId", otherRecruitId,
                                "title", "Admin-assigned starter project",
                                "category", "PROJECT"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.recruitId").value(otherRecruitId))
                .andExpect(jsonPath("$.createdBy").value(adminId))
                .andExpect(jsonPath("$.status").value("TODO"));

        mockMvc.perform(post("/api/v1/tasks")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "recruitId", managerId,
                                "title", "Non-recruit target",
                                "category", "PROJECT"))))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors[*].field", hasItem("recruitId")));

        mockMvc.perform(post("/api/v1/tasks")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "recruitId", 999999L,
                                "title", "Unknown user",
                                "category", "PROJECT"))))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        mockMvc.perform(post("/api/v1/tasks")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "recruitId", otherRecruitId,
                                "title", "Cross-recruit task",
                                "category", "OTHER"))))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        mockMvc.perform(post("/api/v1/tasks")
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "recruitId", otherRecruitId,
                                "title", "Out-of-team recruit task",
                                "category", "OTHER"))))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    @DisplayName("TC-TASK-004 Validation rejects blank title, oversized fields, missing and invalid category enum")
    void validationReturns400ProblemJsonWithFieldErrors() throws Exception {
        mockMvc.perform(post("/api/v1/tasks")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "   "))))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors[*].field", hasItem("title")))
                .andExpect(jsonPath("$.errors[*].field", hasItem("category")));

        mockMvc.perform(post("/api/v1/tasks")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "title", "x".repeat(201),
                                "description", "d".repeat(4001),
                                "category", "TRAINING"))))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors[*].field", hasItem("title")))
                .andExpect(jsonPath("$.errors[*].field", hasItem("description")));

        mockMvc.perform(post("/api/v1/tasks")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Valid title\",\"category\":\"NOT_A_VALID_CATEGORY\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        long taskId = createTask(recruitToken, null, "Editable task", TaskCategory.DOCUMENTATION, null);
        mockMvc.perform(put("/api/v1/tasks/" + taskId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "", "category", "DOCUMENTATION"))))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors[*].field", hasItem("title")));

        mockMvc.perform(patch("/api/v1/tasks/" + taskId + "/status")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors[*].field", hasItem("status")));
    }

    @Test
    @DisplayName("TC-TASK-005 Full G5 allowed status transitions succeed via PATCH /status")
    void allAllowedStatusTransitionsSucceed() throws Exception {
        // Path 1: TODO -> IN_PROGRESS -> BLOCKED -> IN_PROGRESS -> DONE -> IN_PROGRESS
        long taskA = createTask(recruitToken, null, "Lifecycle path A", TaskCategory.TRAINING, null);
        transitionStatus(recruitToken, taskA, TaskStatus.IN_PROGRESS);
        transitionStatus(recruitToken, taskA, TaskStatus.BLOCKED);
        transitionStatus(recruitToken, taskA, TaskStatus.IN_PROGRESS);
        transitionStatus(recruitToken, taskA, TaskStatus.DONE);
        transitionStatus(recruitToken, taskA, TaskStatus.IN_PROGRESS);

        // Path 2: TODO -> BLOCKED -> IN_PROGRESS -> DONE
        long taskB = createTask(recruitToken, null, "Lifecycle path B", TaskCategory.TRAINING, null);
        transitionStatus(recruitToken, taskB, TaskStatus.BLOCKED);
        transitionStatus(recruitToken, taskB, TaskStatus.IN_PROGRESS);
        transitionStatus(recruitToken, taskB, TaskStatus.DONE);
    }

    @Test
    @DisplayName("TC-TASK-006 Full G5 blocked status transitions return 409 problem+json")
    void allBlockedStatusTransitionsReturn409() throws Exception {
        // From TODO: blocked -> DONE, TODO
        long todoTask = createTask(recruitToken, null, "Todo task", TaskCategory.ORIENTATION, null);
        for (TaskStatus blocked : List.of(TaskStatus.DONE, TaskStatus.TODO)) {
            assertTransitionBlocked(recruitToken, todoTask, blocked, TaskStatus.TODO);
        }

        // From IN_PROGRESS: blocked -> TODO, IN_PROGRESS
        long inProgressTask = createTask(recruitToken, null, "In progress task", TaskCategory.ORIENTATION, null);
        transitionStatus(recruitToken, inProgressTask, TaskStatus.IN_PROGRESS);
        for (TaskStatus blocked : List.of(TaskStatus.TODO, TaskStatus.IN_PROGRESS)) {
            assertTransitionBlocked(recruitToken, inProgressTask, blocked, TaskStatus.IN_PROGRESS);
        }

        // From BLOCKED: blocked -> TODO, DONE, BLOCKED
        long blockedTask = createTask(recruitToken, null, "Blocked task", TaskCategory.ORIENTATION, null);
        transitionStatus(recruitToken, blockedTask, TaskStatus.BLOCKED);
        for (TaskStatus blocked : List.of(TaskStatus.TODO, TaskStatus.DONE, TaskStatus.BLOCKED)) {
            assertTransitionBlocked(recruitToken, blockedTask, blocked, TaskStatus.BLOCKED);
        }

        // From DONE: blocked -> TODO, BLOCKED, DONE
        long doneTask = createTask(recruitToken, null, "Done task", TaskCategory.ORIENTATION, null);
        transitionStatus(recruitToken, doneTask, TaskStatus.IN_PROGRESS);
        transitionStatus(recruitToken, doneTask, TaskStatus.DONE);
        for (TaskStatus blocked : List.of(TaskStatus.TODO, TaskStatus.BLOCKED, TaskStatus.DONE)) {
            assertTransitionBlocked(recruitToken, doneTask, blocked, TaskStatus.DONE);
        }
    }

    @Test
    @DisplayName("TC-TASK-007 completedAt is set on DONE and cleared on reopen to IN_PROGRESS, updating overdue")
    void completedAtSetOnDoneAndClearedOnReopen() throws Exception {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        LocalDate yesterday = today.minusDays(1);

        long overdueTask = createTask(recruitToken, null, "Past-due doc", TaskCategory.DOCUMENTATION, yesterday);
        long dueTodayTask = createTask(recruitToken, null, "Due today doc", TaskCategory.DOCUMENTATION, today);

        mockMvc.perform(get("/api/v1/tasks/" + dueTodayTask).header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.overdue").value(false))
                .andExpect(jsonPath("$.completedAt").isEmpty());

        mockMvc.perform(patch("/api/v1/tasks/" + overdueTask + "/status")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("status", "IN_PROGRESS"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.overdue").value(true))
                .andExpect(jsonPath("$.completedAt").isEmpty());

        String doneBody = mockMvc.perform(patch("/api/v1/tasks/" + overdueTask + "/status")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("status", "DONE"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DONE"))
                .andExpect(jsonPath("$.overdue").value(false))
                .andExpect(jsonPath("$.completedAt").isString())
                .andReturn()
                .getResponse()
                .getContentAsString();
        Instant completedAt = Instant.parse(read(doneBody).get("completedAt").asString());
        assertThat(completedAt).isNotNull();

        mockMvc.perform(patch("/api/v1/tasks/" + overdueTask + "/status")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("status", "IN_PROGRESS"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.overdue").value(true))
                .andExpect(jsonPath("$.completedAt").isEmpty());
    }

    @Test
    @DisplayName("TC-TASK-008 List filters by recruitId, status, category, dueBefore and overdue within role scope")
    void listFiltersAndRoleScoping() throws Exception {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        long overdueTraining =
                createTask(recruitToken, null, "Overdue training", TaskCategory.TRAINING, today.minusDays(2));
        long donePastTraining =
                createTask(recruitToken, null, "Done training", TaskCategory.TRAINING, today.minusDays(4));
        long futureDoc =
                createTask(recruitToken, null, "Future documentation", TaskCategory.DOCUMENTATION, today.plusDays(4));
        long otherRecruitTask =
                createTask(otherRecruitToken, null, "Other recruit task", TaskCategory.TRAINING, today.minusDays(1));

        transitionStatus(recruitToken, donePastTraining, TaskStatus.IN_PROGRESS);
        transitionStatus(recruitToken, donePastTraining, TaskStatus.DONE);

        // Role scoping: recruit=3, manager=3, admin=4
        mockMvc.perform(get("/api/v1/tasks").header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.items[*].id", not(hasItem((int) otherRecruitTask))));
        mockMvc.perform(get("/api/v1/tasks").header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.items[*].id", not(hasItem((int) otherRecruitTask))));
        mockMvc.perform(get("/api/v1/tasks").header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(4));

        // overdue=true excludes DONE tasks even with past dueDate
        mockMvc.perform(get("/api/v1/tasks?overdue=true").header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(overdueTraining));

        // overdue=false returns DONE + future tasks
        mockMvc.perform(get("/api/v1/tasks?overdue=false").header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));

        // status filter
        mockMvc.perform(get("/api/v1/tasks?status=DONE").header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(donePastTraining));

        // category filter
        mockMvc.perform(get("/api/v1/tasks?category=DOCUMENTATION")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(futureDoc));

        // dueBefore filter (strictly less than date)
        mockMvc.perform(get("/api/v1/tasks?dueBefore=" + today.minusDays(2))
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(donePastTraining));

        // recruitId filter: admin sees other recruit's task; recruit/manager filtering out-of-scope sees empty page
        mockMvc.perform(get("/api/v1/tasks?recruitId=" + otherRecruitId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(otherRecruitTask));

        mockMvc.perform(get("/api/v1/tasks?recruitId=" + otherRecruitId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        mockMvc.perform(get("/api/v1/tasks?recruitId=" + otherRecruitId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    @DisplayName("TC-TASK-009 List tasks supports pagination, default dueDate asc sort, and rejects invalid sort")
    void listSupportsPaginationDefaultSortAndRejectsInvalidSort() throws Exception {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        long third = createTask(recruitToken, null, "Z task", TaskCategory.OTHER, today.plusDays(10));
        long first = createTask(recruitToken, null, "A task", TaskCategory.OTHER, today.plusDays(1));
        long second = createTask(recruitToken, null, "M task", TaskCategory.OTHER, today.plusDays(5));

        // Default sort: dueDate ascending
        mockMvc.perform(get("/api/v1/tasks").header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.items[0].id").value(first))
                .andExpect(jsonPath("$.items[1].id").value(second))
                .andExpect(jsonPath("$.items[2].id").value(third));

        // Pagination page 0 and page 1 with size=2
        String page0 = mockMvc.perform(get("/api/v1/tasks?page=0&size=2&sort=dueDate,asc")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.items[0].id").value(first))
                .andExpect(jsonPath("$.items[1].id").value(second))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(read(page0).get("items")).hasSize(2);

        String page1 = mockMvc.perform(get("/api/v1/tasks?page=1&size=2&sort=dueDate,asc")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.items[0].id").value(third))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(read(page1).get("items")).hasSize(1);

        // Explicit sort by title descending
        mockMvc.perform(get("/api/v1/tasks?sort=title,desc").header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(third))
                .andExpect(jsonPath("$.items[1].id").value(second))
                .andExpect(jsonPath("$.items[2].id").value(first));

        // Invalid sort property -> 400 problem+json
        mockMvc.perform(get("/api/v1/tasks?sort=nonExistentField,asc")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors[0].field").value("sort"));
    }

    @Test
    @DisplayName("TC-TASK-010 Recruit edits/deletes own task, cannot edit/delete manager task, out-of-scope is 404")
    void recruitEditAndDeleteOwnership() throws Exception {
        long ownTask = createTask(recruitToken, null, "Recruit own task", TaskCategory.TRAINING, null);
        long managerTask = createTask(managerToken, recruitId, "Manager assigned task", TaskCategory.MEETING, null);
        long otherTask = createTask(otherRecruitToken, null, "Other recruit task", TaskCategory.OTHER, null);

        // Recruit can edit and delete own-created task
        mockMvc.perform(put("/api/v1/tasks/" + ownTask)
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "title", "Recruit own task updated",
                                "description", "Added details",
                                "category", "DOCUMENTATION"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Recruit own task updated"))
                .andExpect(jsonPath("$.category").value("DOCUMENTATION"));

        mockMvc.perform(delete("/api/v1/tasks/" + ownTask).header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/tasks/" + ownTask).header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        // Recruit CANNOT edit or delete manager-created task (403)
        mockMvc.perform(put("/api/v1/tasks/" + managerTask)
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "Unauthorized edit", "category", "MEETING"))))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        mockMvc.perform(delete("/api/v1/tasks/" + managerTask).header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        // Recruit CAN still update status on manager-created task
        transitionStatus(recruitToken, managerTask, TaskStatus.IN_PROGRESS);

        // Out-of-scope task -> 404 across GET, PUT, PATCH, DELETE
        mockMvc.perform(get("/api/v1/tasks/" + otherTask).header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        mockMvc.perform(put("/api/v1/tasks/" + otherTask)
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "IDOR edit", "category", "OTHER"))))
                .andExpect(status().isNotFound());
        mockMvc.perform(patch("/api/v1/tasks/" + otherTask + "/status")
                        .header(HttpHeaders.AUTHORIZATION, bearer(recruitToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("status", "IN_PROGRESS"))))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/v1/tasks/" + otherTask).header(HttpHeaders.AUTHORIZATION, bearer(recruitToken)))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("TC-TASK-011 Manager edits and deletes team recruit tasks and receives 404 for out-of-scope tasks")
    void managerEditAndDeleteOwnership() throws Exception {
        long teamRecruitTask = createTask(recruitToken, null, "Recruit created", TaskCategory.PROJECT, null);
        long managerCreatedTask = createTask(managerToken, recruitId, "Manager created", TaskCategory.MEETING, null);
        long outOfTeamTask = createTask(otherRecruitToken, null, "Unassigned recruit", TaskCategory.OTHER, null);

        // Manager can edit and delete recruit-created task on their team
        mockMvc.perform(put("/api/v1/tasks/" + teamRecruitTask)
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "Manager refined", "category", "PROJECT"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Manager refined"));
        mockMvc.perform(delete("/api/v1/tasks/" + teamRecruitTask)
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isNoContent());

        // Manager can edit, change status, and delete manager-created team task
        transitionStatus(managerToken, managerCreatedTask, TaskStatus.IN_PROGRESS);
        mockMvc.perform(delete("/api/v1/tasks/" + managerCreatedTask)
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isNoContent());

        // Out-of-scope task -> 404 across GET, PUT, PATCH, DELETE
        mockMvc.perform(get("/api/v1/tasks/" + outOfTeamTask).header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        mockMvc.perform(put("/api/v1/tasks/" + outOfTeamTask)
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "Out of scope edit", "category", "OTHER"))))
                .andExpect(status().isNotFound());
        mockMvc.perform(patch("/api/v1/tasks/" + outOfTeamTask + "/status")
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("status", "IN_PROGRESS"))))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/v1/tasks/" + outOfTeamTask)
                        .header(HttpHeaders.AUTHORIZATION, bearer(managerToken)))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("TC-TASK-012 Admin manages any task, missing ID returns 404, and unauthenticated requests return 401")
    void adminFullAccessAndAuthenticationEnforcement() throws Exception {
        long otherTask = createTask(otherRecruitToken, null, "Unassigned task", TaskCategory.ACCESS_SETUP, null);

        mockMvc.perform(get("/api/v1/tasks/" + otherTask).header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(otherTask));

        mockMvc.perform(put("/api/v1/tasks/" + otherTask)
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "Admin corrected title", "category", "ACCESS_SETUP"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Admin corrected title"));

        transitionStatus(adminToken, otherTask, TaskStatus.IN_PROGRESS);

        mockMvc.perform(delete("/api/v1/tasks/" + otherTask).header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/tasks/999999").header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        // Unauthenticated requests to all task endpoints -> 401 problem+json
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
    @DisplayName("TC-TASK-012b Disallowed role receives 403 problem+json on tasks endpoint")
    void disallowedRoleReceives403() throws Exception {
        mockMvc.perform(get("/api/v1/tasks"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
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

    private void transitionStatus(String token, long taskId, TaskStatus target) throws Exception {
        mockMvc.perform(patch("/api/v1/tasks/" + taskId + "/status")
                        .header(HttpHeaders.AUTHORIZATION, bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("status", target.name()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(target.name()));
    }

    private void assertTransitionBlocked(String token, long taskId, TaskStatus target, TaskStatus expectedUnchanged)
            throws Exception {
        mockMvc.perform(patch("/api/v1/tasks/" + taskId + "/status")
                        .header(HttpHeaders.AUTHORIZATION, bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("status", target.name()))))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        mockMvc.perform(get("/api/v1/tasks/" + taskId).header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(expectedUnchanged.name()));
    }
}

/** Package-private runner matching Maven Surefire's default {@code *Test} include pattern. */
class TaskApiSuiteTest extends TaskApiTestSuite {}
