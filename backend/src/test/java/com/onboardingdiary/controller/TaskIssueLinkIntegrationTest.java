package com.onboardingdiary.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.onboardingdiary.domain.AccountStatus;
import com.onboardingdiary.domain.Department;
import com.onboardingdiary.domain.Issue;
import com.onboardingdiary.domain.IssueSeverity;
import com.onboardingdiary.domain.IssueStatus;
import com.onboardingdiary.domain.Task;
import com.onboardingdiary.domain.TaskCategory;
import com.onboardingdiary.domain.TaskPriority;
import com.onboardingdiary.domain.TaskStatus;
import com.onboardingdiary.domain.User;
import com.onboardingdiary.domain.UserRole;
import com.onboardingdiary.repository.AuditEventRepository;
import com.onboardingdiary.repository.AdditionalNoteRepository;
import com.onboardingdiary.repository.DepartmentRepository;
import com.onboardingdiary.repository.FeedbackRepository;
import com.onboardingdiary.repository.IssueRepository;
import com.onboardingdiary.repository.TaskCategoryRepository;
import com.onboardingdiary.repository.TaskIssueLinkRepository;
import com.onboardingdiary.repository.TaskRepository;
import com.onboardingdiary.repository.UserRepository;
import com.onboardingdiary.security.JwtService;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** US-58 Manager-assigned tasks and US-59 task/issue links with automatic blocking. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TaskIssueLinkIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private AuditEventRepository auditEventRepository;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private TaskCategoryRepository taskCategoryRepository;
    @Autowired private TaskRepository taskRepository;
    @Autowired private IssueRepository issueRepository;
    @Autowired private TaskIssueLinkRepository linkRepository;
    @Autowired private FeedbackRepository feedbackRepository;
    @Autowired private AdditionalNoteRepository noteRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtService jwtService;

    private TaskCategory category;
    private User admin;
    private User manager;
    private User otherManager;
    private User recruit;
    private User otherRecruit;
    private User foreignRecruit;

    @BeforeEach
    void setUp() {
        auditEventRepository.deleteAll();
        linkRepository.deleteAll();
        taskRepository.deleteAll();
        issueRepository.deleteAll();
        feedbackRepository.deleteAll();
        noteRepository.deleteAll();
        userRepository.findAll().forEach(u -> {
            if (u.getManager() != null) {
                u.setManager(null);
                userRepository.saveAndFlush(u);
            }
        });
        userRepository.findAll().stream()
                .filter(u -> !"admin@onboardingdiary.local".equalsIgnoreCase(u.getEmail()))
                .forEach(userRepository::delete);

        Department engineering = departmentRepository.findByCode("ENGINEERING").orElseThrow();
        category = taskCategoryRepository.findByCode("TRAINING").orElseThrow();
        admin = userRepository.findByEmailIgnoreCase("admin@onboardingdiary.local").orElseThrow();
        manager = saveUser("mgr@links.test", "Morgan Manager", UserRole.MANAGER, engineering, null);
        otherManager = saveUser("mgr2@links.test", "Nadia Manager", UserRole.MANAGER, engineering, null);
        recruit = saveUser("rec@links.test", "Riley Recruit", UserRole.RECRUIT, engineering, manager);
        otherRecruit = saveUser("other@links.test", "Olive Other", UserRole.RECRUIT, engineering, manager);
        foreignRecruit = saveUser("foreign@links.test", "Fay Foreign", UserRole.RECRUIT, engineering, otherManager);
    }

    // ---- US-58 Manager-assigned tasks ----

    @Test
    void managerCreatesPublishedTodoTaskForOwnRecruit() throws Exception {
        createTask(manager, Map.of("assigneeId", recruit.getId(), "initialStatus", "TODO"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("TODO"))
                .andExpect(jsonPath("$.creatorId").value(manager.getId().toString()))
                .andExpect(jsonPath("$.assigneeId").value(recruit.getId().toString()))
                .andExpect(jsonPath("$.managerId").value(manager.getId().toString()))
                .andExpect(jsonPath("$.departmentName").value("Engineering"));
        createTask(manager, Map.of("assigneeId", recruit.getId()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("TODO"));
    }

    @Test
    void managerTaskCreationIsRestricted() throws Exception {
        createTask(manager, Map.of("assigneeId", foreignRecruit.getId()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_ASSIGNEE"));
        createTask(manager, Map.of("assigneeId", otherManager.getId()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_ASSIGNEE"));
        createTask(manager, Map.of())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("ASSIGNEE_REQUIRED"));
        createTask(manager, Map.of("assigneeId", recruit.getId(), "initialStatus", "DRAFT"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INITIAL_STATUS"));
        createTask(admin, Map.of("assigneeId", recruit.getId()))
                .andExpect(status().isForbidden());
        createTask(recruit, Map.of("assigneeId", otherRecruit.getId()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_ASSIGNEE"));

        recruit.setAccountStatus(AccountStatus.DISABLED);
        userRepository.saveAndFlush(recruit);
        createTask(manager, Map.of("assigneeId", recruit.getId()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_ASSIGNEE"));
        assertThat(taskRepository.count()).isZero();
    }

    @Test
    void managerEditsDetailsAndAssigneeAdvancesStatus() throws Exception {
        Task task = task(manager, recruit, TaskStatus.TODO);

        patchTask(recruit, task, Map.of("title", "Recruit rename"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("TASK_FIELD_NOT_EDITABLE"));
        patchTask(manager, task, Map.of("title", "Manager rename", "priority", "HIGH"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Manager rename"));
        patchTask(manager, reload(task), Map.of("status", "IN_PROGRESS"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("TASK_STATUS_NOT_EDITABLE"));
        patchTask(recruit, reload(task), Map.of("status", "IN_PROGRESS"))
                .andExpect(status().isOk());
        patchTask(otherManager, reload(task), Map.of("title", "Not mine"))
                .andExpect(status().isNotFound());
        patchTask(recruit, reload(task), Map.of("status", "COMPLETED")).andExpect(status().isOk());
        patchTask(manager, reload(task), Map.of("title", "Too late"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("TERMINAL_STATE_IMMUTABLE"));

        Task recruitOwn = task(recruit, recruit, TaskStatus.TODO);
        patchTask(manager, recruitOwn, Map.of("title", "Manager edits recruit task"))
                .andExpect(status().isForbidden());
    }

    @Test
    void handoverMovesManagerTaskRightsToNewManager() throws Exception {
        Task task = task(manager, recruit, TaskStatus.TODO);
        recruit.setManager(otherManager);
        userRepository.saveAndFlush(recruit);
        Task stamped = taskRepository.findById(task.getId()).orElseThrow();
        stamped.setManager(otherManager);
        taskRepository.saveAndFlush(stamped);

        patchTask(manager, reload(task), Map.of("title", "Old manager"))
                .andExpect(status().isNotFound());
        patchTask(otherManager, reload(task), Map.of("title", "New manager"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("New manager"));
        mockMvc.perform(delete("/api/tasks/{id}", task.getId()).header("Authorization", bearer(otherManager)))
                .andExpect(status().isNoContent());
    }

    @Test
    void managerDeletesOnlyUntouchedTodoTasks() throws Exception {
        Task started = task(manager, recruit, TaskStatus.IN_PROGRESS);
        mockMvc.perform(delete("/api/tasks/{id}", started.getId()).header("Authorization", bearer(manager)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("DELETE_NOT_ALLOWED"));

        Task linked = task(manager, recruit, TaskStatus.TODO);
        Issue issue = issue(recruit, IssueStatus.RESOLVED);
        linkRepository.saveAndFlush(new com.onboardingdiary.domain.TaskIssueLink(
                linked, issue, recruit, java.time.Instant.now()));
        mockMvc.perform(delete("/api/tasks/{id}", linked.getId()).header("Authorization", bearer(manager)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("DELETE_NOT_ALLOWED"));

        Task untouched = task(manager, recruit, TaskStatus.TODO);
        mockMvc.perform(delete("/api/tasks/{id}", untouched.getId()).header("Authorization", bearer(recruit)))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/tasks/{id}", untouched.getId()).header("Authorization", bearer(manager)))
                .andExpect(status().isNoContent());
    }

    // ---- US-59 links & blocking ----

    @Test
    void linkingOpenIssueBlocksTaskFromEitherSide() throws Exception {
        Task fromTaskSide = task(recruit, recruit, TaskStatus.TODO);
        Issue first = issue(recruit, IssueStatus.OPEN);
        linkFromTask(fromTaskSide, Map.of("issueId", first.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("BLOCKED"));

        Task fromIssueSide = task(recruit, recruit, TaskStatus.IN_PROGRESS);
        Issue second = issue(recruit, IssueStatus.IN_PROGRESS);
        linkFromIssue(second, Map.of("taskId", fromIssueSide.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(second.getId().toString()));
        assertThat(reload(fromIssueSide).getStatus()).isEqualTo(TaskStatus.BLOCKED);

        mockMvc.perform(get("/api/tasks/{id}/issues", fromTaskSide.getId()).header("Authorization", bearer(recruit)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(first.getId().toString()))
                .andExpect(jsonPath("$[0].status").value("OPEN"));
        mockMvc.perform(get("/api/issues/{id}/tasks", second.getId()).header("Authorization", bearer(manager)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(fromIssueSide.getId().toString()))
                .andExpect(jsonPath("$[0].status").value("BLOCKED"));
    }

    @Test
    void linkRulesAreEnforced() throws Exception {
        Task task = task(recruit, recruit, TaskStatus.TODO);
        linkFromTask(task, Map.of("issueId", issue(recruit, IssueStatus.DRAFT).getId()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("ISSUE_DRAFT_NOT_LINKABLE"));
        linkFromTask(task, Map.of("issueId", issue(recruit, IssueStatus.RESOLVED).getId()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("LINK_TARGET_CLOSED"));
        linkFromTask(task, Map.of("issueId", issue(otherRecruit, IssueStatus.OPEN).getId()))
                .andExpect(status().isNotFound());
        linkFromTask(task, Map.of())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_LINK_REQUEST"));
        linkFromTask(task, Map.of("issueId", UUID.randomUUID(), "version", 99))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("OPTIMISTIC_LOCK_CONFLICT"));

        Task completed = task(recruit, recruit, TaskStatus.COMPLETED);
        Issue open = issue(recruit, IssueStatus.OPEN);
        linkFromIssue(open, Map.of("taskId", completed.getId()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("LINK_TARGET_CLOSED"));
        linkFromIssue(open, Map.of("taskId", task(otherRecruit, otherRecruit, TaskStatus.TODO).getId()))
                .andExpect(status().isNotFound());

        // A Manager-assigned task to the same recruit links fine; a mismatched assignee is rejected.
        Task assigned = task(manager, recruit, TaskStatus.TODO);
        linkFromIssue(open, Map.of("taskId", assigned.getId())).andExpect(status().isOk());
        linkFromIssue(open, Map.of("taskId", assigned.getId()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("LINK_ALREADY_EXISTS"));

        mockMvc.perform(post("/api/tasks/{id}/links", assigned.getId())
                        .header("Authorization", bearer(manager))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("issueId", open.getId(), "version", reload(assigned).getVersion()))))
                .andExpect(status().isForbidden());
    }

    @Test
    void manualBlockedRequiresLinkAndBlockedCannotComplete() throws Exception {
        Task task = task(recruit, recruit, TaskStatus.IN_PROGRESS);
        patchTask(recruit, task, Map.of("status", "BLOCKED"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("BLOCKED_REQUIRES_OPEN_ISSUE"));

        linkFromTask(task, Map.of("newIssue", newIssueBody())).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("BLOCKED"));
        assertThat(issueRepository.findAll()).singleElement()
                .satisfies(created -> assertThat(created.getStatus()).isEqualTo(IssueStatus.OPEN));

        patchTask(recruit, reload(task), Map.of("status", "COMPLETED"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("INVALID_STATE_TRANSITION"));
        patchTask(recruit, reload(task), Map.of("status", "IN_PROGRESS"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("INVALID_STATE_TRANSITION"));
    }

    @Test
    void publishingDraftWithOpenIssueEntersBlocked() throws Exception {
        Task draft = task(recruit, recruit, TaskStatus.DRAFT);
        Issue open = issue(recruit, IssueStatus.OPEN);
        linkFromTask(draft, Map.of("issueId", open.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DRAFT"));

        mockMvc.perform(get("/api/issues/{id}/tasks", open.getId()).header("Authorization", bearer(manager)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", Matchers.hasSize(0)));

        patchTask(recruit, reload(draft), Map.of("status", "TODO"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("BLOCKED"))
                .andExpect(jsonPath("$.managerId").value(manager.getId().toString()));
    }

    @Test
    void resolvingLastIssueOrUnlinkingUnblocks() throws Exception {
        Task task = task(recruit, recruit, TaskStatus.TODO);
        Issue first = issue(recruit, IssueStatus.OPEN);
        Issue second = issue(recruit, IssueStatus.OPEN);
        linkFromTask(task, Map.of("issueId", first.getId())).andExpect(status().isOk());
        linkFromIssue(second, Map.of("taskId", task.getId())).andExpect(status().isOk());

        resolve(first).andExpect(status().isOk());
        assertThat(reload(task).getStatus()).isEqualTo(TaskStatus.BLOCKED);

        mockMvc.perform(delete("/api/issues/{id}/links/{taskId}", second.getId(), task.getId())
                        .param("version", String.valueOf(issueRepository.findById(second.getId()).orElseThrow().getVersion()))
                        .header("Authorization", bearer(recruit)))
                .andExpect(status().isOk());
        assertThat(reload(task).getStatus()).isEqualTo(TaskStatus.IN_PROGRESS);

        // Resolved link stays visible and cannot be removed.
        mockMvc.perform(get("/api/tasks/{id}/issues", task.getId()).header("Authorization", bearer(recruit)))
                .andExpect(jsonPath("$[*].id", Matchers.contains(first.getId().toString())));
        mockMvc.perform(delete("/api/tasks/{id}/links/{issueId}", task.getId(), first.getId())
                        .param("version", String.valueOf(reload(task).getVersion()))
                        .header("Authorization", bearer(recruit)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("LINK_TARGET_CLOSED"));

        Task other = task(recruit, recruit, TaskStatus.TODO);
        Issue third = issue(recruit, IssueStatus.OPEN);
        linkFromTask(other, Map.of("issueId", third.getId())).andExpect(status().isOk());
        mockMvc.perform(delete("/api/tasks/{id}/links/{issueId}", other.getId(), third.getId())
                        .param("version", String.valueOf(reload(other).getVersion()))
                        .header("Authorization", bearer(recruit)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"));
    }

    @Test
    void newTaskFromIssueIsCreatedAndLinked() throws Exception {
        Issue open = issue(recruit, IssueStatus.OPEN);
        Map<String, Object> newTask = new HashMap<>(taskBody());
        newTask.put("initialStatus", "TODO");
        linkFromIssue(open, Map.of("newTask", newTask)).andExpect(status().isOk());
        Task created = taskRepository.findAll().get(0);
        assertThat(created.getStatus()).isEqualTo(TaskStatus.BLOCKED);
        assertThat(created.getCreator().getId()).isEqualTo(recruit.getId());

        linkFromIssue(open, Map.of("newTask", taskBody())).andExpect(status().isOk());
        assertThat(taskRepository.findAll()).extracting(Task::getStatus)
                .containsExactlyInAnyOrder(TaskStatus.BLOCKED, TaskStatus.DRAFT);
    }

    @Test
    void blockedIsLeftOnlyByAutomaticUnblocking() {
        assertThat(TaskStatus.BLOCKED.isPublished()).isTrue();
        assertThat(TaskStatus.BLOCKED.isTerminal()).isFalse();
        assertThat(TaskStatus.TODO.canTransitionTo(TaskStatus.BLOCKED)).isTrue();
        assertThat(TaskStatus.BLOCKED.canTransitionTo(TaskStatus.IN_PROGRESS)).isFalse();
        assertThat(TaskStatus.BLOCKED.canTransitionTo(TaskStatus.COMPLETED)).isFalse();
    }

    @Test
    void concurrentResolveAndLinkNeverLeaveTaskBlockedByClosedIssue() throws Exception {
        for (int round = 0; round < 5; round++) {
            Task task = task(recruit, recruit, TaskStatus.IN_PROGRESS);
            Issue issue = issue(recruit, IssueStatus.OPEN);
            issue.setResolutionNotes("Fixed");
            issue = issueRepository.saveAndFlush(issue);
            long taskVersion = task.getVersion();
            long issueVersion = issue.getVersion();
            Issue target = issue;

            CountDownLatch start = new CountDownLatch(1);
            ExecutorService pool = Executors.newFixedThreadPool(2);
            try {
                Callable<Integer> link = () -> {
                    start.await();
                    return mockMvc.perform(post("/api/tasks/{id}/links", task.getId())
                                    .header("Authorization", bearer(recruit))
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(json(Map.of("issueId", target.getId(), "version", taskVersion))))
                            .andReturn().getResponse().getStatus();
                };
                Callable<Integer> resolve = () -> {
                    start.await();
                    return mockMvc.perform(patch("/api/issues/{id}", target.getId())
                                    .header("Authorization", bearer(recruit))
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(json(Map.of("status", "RESOLVED", "version", issueVersion))))
                            .andReturn().getResponse().getStatus();
                };
                Future<Integer> linked = pool.submit(link);
                Future<Integer> resolved = pool.submit(resolve);
                start.countDown();
                assertThat(resolved.get(30, TimeUnit.SECONDS)).isEqualTo(200);
                assertThat(linked.get(30, TimeUnit.SECONDS)).isIn(200, 409);
            } finally {
                pool.shutdownNow();
            }
            assertThat(reload(task).getStatus()).isEqualTo(TaskStatus.IN_PROGRESS);
        }
    }

    @Test
    void concurrentResolveOfBothLinkedIssuesUnblocksTask() throws Exception {
        for (int round = 0; round < 5; round++) {
            Task task = task(recruit, recruit, TaskStatus.IN_PROGRESS);
            Issue first = issue(recruit, IssueStatus.OPEN);
            Issue second = issue(recruit, IssueStatus.OPEN);
            linkFromTask(task, Map.of("issueId", first.getId())).andExpect(status().isOk());
            linkFromTask(task, Map.of("issueId", second.getId())).andExpect(status().isOk());
            assertThat(reload(task).getStatus()).isEqualTo(TaskStatus.BLOCKED);

            CountDownLatch start = new CountDownLatch(1);
            ExecutorService pool = Executors.newFixedThreadPool(2);
            Map<UUID, Integer> results = new ConcurrentHashMap<>();
            try {
                List<Future<?>> futures = new ArrayList<>();
                for (Issue issue : List.of(first, second)) {
                    long version = issueRepository.findById(issue.getId()).orElseThrow().getVersion();
                    futures.add(pool.submit(() -> {
                        start.await();
                        results.put(issue.getId(), mockMvc.perform(patch("/api/issues/{id}", issue.getId())
                                        .header("Authorization", bearer(recruit))
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(json(Map.of("status", "RESOLVED", "resolutionNotes", "Fixed",
                                                "version", version))))
                                .andReturn().getResponse().getStatus());
                        return null;
                    }));
                }
                start.countDown();
                for (Future<?> future : futures) {
                    future.get(30, TimeUnit.SECONDS);
                }
            } finally {
                pool.shutdownNow();
            }
            assertThat(results.values()).allMatch(code -> code == 200 || code == 409);
            boolean anyOpen = List.of(first, second).stream()
                    .map(issue -> issueRepository.findById(issue.getId()).orElseThrow().getStatus())
                    .anyMatch(s -> s != IssueStatus.RESOLVED);
            assertThat(reload(task).getStatus()).isEqualTo(anyOpen ? TaskStatus.BLOCKED : TaskStatus.IN_PROGRESS);
        }
    }

    // ---- helpers ----

    private ResultActions createTask(User user, Map<String, Object> extra) throws Exception {
        Map<String, Object> body = new HashMap<>(taskBody());
        body.putAll(extra);
        return mockMvc.perform(post("/api/tasks")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(body)));
    }

    private Map<String, Object> taskBody() {
        return Map.of(
                "entryDate", "2026-12-03",
                "title", "Set up laptop",
                "description", "Install tools",
                "categoryId", category.getId(),
                "priority", "MEDIUM"
        );
    }

    private Map<String, Object> newIssueBody() {
        return Map.of(
                "entryDate", "2026-12-03",
                "title", "VPN access missing",
                "description", "Cannot reach repo",
                "severity", "HIGH"
        );
    }

    private ResultActions patchTask(User user, Task task, Map<String, Object> changes) throws Exception {
        Map<String, Object> body = new HashMap<>(changes);
        body.put("version", task.getVersion());
        return mockMvc.perform(patch("/api/tasks/{id}", task.getId())
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(body)));
    }

    private ResultActions linkFromTask(Task task, Map<String, Object> request) throws Exception {
        Map<String, Object> body = new HashMap<>(request);
        body.putIfAbsent("version", reload(task).getVersion());
        return mockMvc.perform(post("/api/tasks/{id}/links", task.getId())
                .header("Authorization", bearer(recruit))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(body)));
    }

    private ResultActions linkFromIssue(Issue issue, Map<String, Object> request) throws Exception {
        Map<String, Object> body = new HashMap<>(request);
        body.putIfAbsent("version", issueRepository.findById(issue.getId()).orElseThrow().getVersion());
        return mockMvc.perform(post("/api/issues/{id}/links", issue.getId())
                .header("Authorization", bearer(recruit))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(body)));
    }

    private ResultActions resolve(Issue issue) throws Exception {
        Issue current = issueRepository.findById(issue.getId()).orElseThrow();
        return mockMvc.perform(patch("/api/issues/{id}", issue.getId())
                .header("Authorization", bearer(recruit))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("status", "RESOLVED", "resolutionNotes", "Fixed", "version", current.getVersion()))));
    }

    private Task reload(Task task) {
        return taskRepository.findById(task.getId()).orElseThrow();
    }

    private Task task(User creator, User assignee, TaskStatus status) {
        Task task = new Task();
        task.setCreator(creator);
        task.setAssignee(assignee);
        task.setEntryDate(LocalDate.of(2026, 12, 2));
        task.setTitle("Task " + UUID.randomUUID());
        task.setDescription("Task description");
        task.setCategory(category);
        task.setPriority(TaskPriority.MEDIUM);
        task.setStatus(status);
        if (status.isPublished()) {
            task.setDepartment(assignee.getDepartment());
            task.setManager(assignee.getManager());
        }
        return taskRepository.saveAndFlush(task);
    }

    private Issue issue(User owner, IssueStatus status) {
        Issue issue = new Issue();
        issue.setOwner(owner);
        issue.setEntryDate(LocalDate.of(2026, 12, 2));
        issue.setTitle("Issue " + UUID.randomUUID());
        issue.setDescription("Issue description");
        issue.setSeverity(IssueSeverity.MEDIUM);
        issue.setStatus(status);
        if (status == IssueStatus.RESOLVED) {
            issue.setResolutionNotes("Done");
        }
        if (status.isPublished()) {
            issue.setDepartment(owner.getDepartment());
            issue.setManager(owner.getManager());
        }
        return issueRepository.saveAndFlush(issue);
    }

    private String json(Object body) throws Exception {
        return objectMapper.writeValueAsString(body);
    }

    private String bearer(User user) {
        return "Bearer " + jwtService.generateToken(user);
    }

    private User saveUser(String email, String name, UserRole role, Department dept, User mgr) {
        User user = new User();
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode("Password123!"));
        user.setName(name);
        user.setRole(role);
        user.setAccountStatus(AccountStatus.ACTIVE);
        user.setDepartment(dept);
        user.setManager(mgr);
        return userRepository.saveAndFlush(user);
    }
}
