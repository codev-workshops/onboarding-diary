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
import com.onboardingdiary.domain.AdditionalNote;
import com.onboardingdiary.domain.Comment;
import com.onboardingdiary.domain.DiaryEntityType;
import com.onboardingdiary.domain.Feedback;
import com.onboardingdiary.domain.FeedbackStatus;
import com.onboardingdiary.domain.FeedbackType;
import com.onboardingdiary.domain.NoteStatus;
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
import com.onboardingdiary.repository.CommentRepository;
import com.onboardingdiary.repository.DepartmentRepository;
import com.onboardingdiary.repository.FeedbackRepository;
import com.onboardingdiary.repository.IssueRepository;
import com.onboardingdiary.repository.TaskCategoryRepository;
import com.onboardingdiary.repository.TaskIssueLinkRepository;
import com.onboardingdiary.repository.TaskRepository;
import com.onboardingdiary.repository.UserRepository;
import com.onboardingdiary.security.JwtService;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

/** US-60 comments and US-61 Manager acknowledge & close. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CommentIntegrationTest {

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
    @Autowired private CommentRepository commentRepository;
    @Autowired private EntityManager entityManager;
    @Autowired private TransactionTemplate transactionTemplate;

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
        commentRepository.deleteAll();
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
        manager = saveUser("mgr@comments.test", "Morgan Manager", UserRole.MANAGER, engineering, null);
        otherManager = saveUser("mgr2@comments.test", "Nadia Manager", UserRole.MANAGER, engineering, null);
        recruit = saveUser("rec@comments.test", "Riley Recruit", UserRole.RECRUIT, engineering, manager);
        otherRecruit = saveUser("other@comments.test", "Olive Other", UserRole.RECRUIT, engineering, manager);
        foreignRecruit = saveUser("foreign@comments.test", "Fay Foreign", UserRole.RECRUIT, engineering, otherManager);
    }

    @AfterEach
    void tearDown() {
        commentRepository.deleteAll();
    }

    @Test
    void participantsCommentChronologicallyAndAdminReadsOnly() throws Exception {
        Task task = task(manager, recruit, TaskStatus.TODO);
        addComment("tasks", task.getId(), recruit, "First question")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.authorName").value("Riley Recruit"))
                .andExpect(jsonPath("$.authorRole").value("RECRUIT"))
                .andExpect(jsonPath("$.canModify").value(true))
                .andExpect(jsonPath("$.edited").value(false));
        addComment("tasks", task.getId(), manager, "  Manager answer  ")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.body").value("Manager answer"));

        mockMvc.perform(get("/api/tasks/{id}/comments", task.getId()).header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].body").value("First question"))
                .andExpect(jsonPath("$[1].body").value("Manager answer"))
                .andExpect(jsonPath("$[0].canModify").value(false));
        addComment("tasks", task.getId(), admin, "Admin note").andExpect(status().isForbidden());
    }

    @Test
    void commentsRespectParentScopeAndPublication() throws Exception {
        Task task = task(recruit, recruit, TaskStatus.IN_PROGRESS);
        addComment("tasks", task.getId(), otherRecruit, "Hi").andExpect(status().isNotFound());
        addComment("tasks", task.getId(), otherManager, "Hi").andExpect(status().isNotFound());
        mockMvc.perform(get("/api/tasks/{id}/comments", task.getId()).header("Authorization", bearer(otherRecruit)))
                .andExpect(status().isNotFound());

        Task draft = task(recruit, recruit, TaskStatus.DRAFT);
        addComment("tasks", draft.getId(), recruit, "Draft").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("RECORD_NOT_PUBLISHED"));
        addComment("issues", issue(recruit, IssueStatus.DRAFT).getId(), recruit, "Draft")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("RECORD_NOT_PUBLISHED"));

        addComment("issues", issue(recruit, IssueStatus.OPEN).getId(), manager, "On it").andExpect(status().isCreated());
        addComment("feedback", feedback(FeedbackStatus.SUBMITTED).getId(), manager, "Thanks").andExpect(status().isCreated());
        addComment("notes", note(NoteStatus.SHARED_WITH_MANAGER).getId(), recruit, "More").andExpect(status().isCreated());
        addComment("notes", note(NoteStatus.PRIVATE).getId(), manager, "Peek").andExpect(status().isNotFound());
    }

    @Test
    void closedOrCompletedRecordsRejectNewComments() throws Exception {
        addComment("tasks", task(recruit, recruit, TaskStatus.COMPLETED).getId(), recruit, "Late")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("RECORD_CLOSED"));
        addComment("issues", issue(recruit, IssueStatus.RESOLVED).getId(), recruit, "Late")
                .andExpect(jsonPath("$.error.code").value("RECORD_CLOSED"));
        addComment("feedback", feedback(FeedbackStatus.CLOSED).getId(), manager, "Late")
                .andExpect(jsonPath("$.error.code").value("RECORD_CLOSED"));
        addComment("notes", note(NoteStatus.CLOSED).getId(), recruit, "Late")
                .andExpect(jsonPath("$.error.code").value("RECORD_CLOSED"));
    }

    @Test
    void authorEditsAndSoftDeletesWithinWindowOnly() throws Exception {
        Task task = task(recruit, recruit, TaskStatus.IN_PROGRESS);
        String id = commentId(addComment("tasks", task.getId(), recruit, "Typo hree"));

        mockMvc.perform(patch("/api/comments/{id}", id).header("Authorization", bearer(manager))
                        .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("body", "Hijack", "version", 0))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("COMMENT_NOT_ALLOWED"));
        mockMvc.perform(patch("/api/comments/{id}", id).header("Authorization", bearer(recruit))
                        .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("body", "Typo here", "version", 0))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.body").value("Typo here"))
                .andExpect(jsonPath("$.version").value(1));
        mockMvc.perform(patch("/api/comments/{id}", id).header("Authorization", bearer(recruit))
                        .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("body", "Stale", "version", 0))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("OPTIMISTIC_LOCK_CONFLICT"));

        String old = commentId(addComment("tasks", task.getId(), recruit, "Old comment"));
        ageComment(old, 16);
        mockMvc.perform(patch("/api/comments/{id}", old).header("Authorization", bearer(recruit))
                        .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("body", "Edit", "version", 0))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("COMMENT_EDIT_WINDOW_EXPIRED"));
        mockMvc.perform(delete("/api/comments/{id}", old).param("version", "0").header("Authorization", bearer(recruit)))
                .andExpect(jsonPath("$.error.code").value("COMMENT_EDIT_WINDOW_EXPIRED"));

        mockMvc.perform(delete("/api/comments/{id}", id).param("version", "1").header("Authorization", bearer(recruit)))
                .andExpect(status().isNoContent());
        Comment deleted = commentRepository.findById(UUID.fromString(id)).orElseThrow();
        assertThat(deleted.getDeletedAt()).isNotNull();
        mockMvc.perform(get("/api/tasks/{id}/comments", task.getId()).header("Authorization", bearer(recruit)))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].body").value("Old comment"))
                .andExpect(jsonPath("$[0].canModify").value(false));
    }

    @Test
    void commentBodyIsValidated() throws Exception {
        Task task = task(recruit, recruit, TaskStatus.TODO);
        addComment("tasks", task.getId(), recruit, "   ").andExpect(status().isBadRequest());
        addComment("tasks", task.getId(), recruit, "x".repeat(2001)).andExpect(status().isBadRequest());
        addComment("tasks", task.getId(), recruit, "x".repeat(2000)).andExpect(status().isCreated());
    }

    @Test
    void managerTaskWithCommentsCannotBeDeleted() throws Exception {
        Task task = task(manager, recruit, TaskStatus.TODO);
        String id = commentId(addComment("tasks", task.getId(), recruit, "Question"));
        mockMvc.perform(delete("/api/tasks/{id}", task.getId()).header("Authorization", bearer(manager)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("DELETE_NOT_ALLOWED"));

        // A withdrawn comment still counts: the task was discussed, so its history is kept.
        mockMvc.perform(delete("/api/comments/{id}", id).param("version", "0").header("Authorization", bearer(recruit)))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/tasks/{id}", task.getId()).header("Authorization", bearer(manager)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("DELETE_NOT_ALLOWED"));
        assertThat(commentRepository.findById(UUID.fromString(id))).isPresent();
        mockMvc.perform(get("/api/tasks/{id}", task.getId()).header("Authorization", bearer(manager)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.everCommented").value(true));
    }

    @Test
    void taskDeleteWaitsForAConcurrentCommentAndThenRefuses() throws Exception {
        Task task = task(manager, recruit, TaskStatus.TODO);
        CountDownLatch locked = new CountDownLatch(1);
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            // Mimics CommentService.add: lock the parent row, insert, commit a moment later.
            Future<?> commenter = pool.submit(() -> transactionTemplate.executeWithoutResult(tx -> {
                taskRepository.findAllByIdForUpdate(List.of(task.getId()));
                Comment racing = new Comment();
                racing.setEntityType(DiaryEntityType.TASK);
                racing.setEntityId(task.getId());
                racing.setAuthor(userRepository.getReferenceById(recruit.getId()));
                racing.setBody("Racing comment");
                commentRepository.saveAndFlush(racing);
                locked.countDown();
                try {
                    Thread.sleep(500);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }));
            assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();
            mockMvc.perform(delete("/api/tasks/{id}", task.getId()).header("Authorization", bearer(manager)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("DELETE_NOT_ALLOWED"));
            commenter.get(10, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }
        assertThat(taskRepository.findById(task.getId())).isPresent();
        assertThat(commentRepository.existsForEntity(DiaryEntityType.TASK, task.getId())).isTrue();
    }

    // ---- US-61 Manager acknowledge & close ----

    @Test
    void managerAcknowledgesFeedbackWithOptionalComment() throws Exception {
        Feedback feedback = feedback(FeedbackStatus.SUBMITTED);
        acknowledge("feedback", feedback.getId(), recruit, Map.of("version", 0)).andExpect(status().isForbidden());
        acknowledge("feedback", feedback.getId(), otherManager, Map.of("version", 0)).andExpect(status().isNotFound());
        acknowledge("feedback", feedback.getId(), manager, Map.of("version", 7))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("OPTIMISTIC_LOCK_CONFLICT"));
        acknowledge("feedback", feedback.getId(), manager, Map.of("version", 0, "comment", "Thanks, noted."))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"));
        mockMvc.perform(get("/api/feedback/{id}/comments", feedback.getId()).header("Authorization", bearer(recruit)))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].body").value("Thanks, noted."))
                .andExpect(jsonPath("$[0].authorRole").value("MANAGER"))
                .andExpect(jsonPath("$[0].canModify").value(false));
        acknowledge("feedback", feedback.getId(), manager, Map.of("version", 1))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("TERMINAL_STATE_IMMUTABLE"));
        addComment("feedback", feedback.getId(), recruit, "Reply").andExpect(jsonPath("$.error.code").value("RECORD_CLOSED"));
    }

    @Test
    void managerAcknowledgesSharedNoteWithoutComment() throws Exception {
        AdditionalNote note = note(NoteStatus.SHARED_WITH_MANAGER);
        acknowledge("notes", note.getId(), manager, Map.of("version", 0))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"));
        assertThat(commentRepository.existsForEntity(DiaryEntityType.NOTE, note.getId())).isFalse();
        acknowledge("notes", note(NoteStatus.PRIVATE).getId(), manager, Map.of("version", 0))
                .andExpect(status().isNotFound());
        acknowledge("feedback", feedback(FeedbackStatus.SUBMITTED).getId(), manager,
                Map.of("version", 0, "comment", "x".repeat(2001)))
                .andExpect(status().isBadRequest());
    }

    // ---- helpers ----

    private ResultActions addComment(String parent, UUID id, User user, String body) throws Exception {
        return mockMvc.perform(post("/api/{parent}/{id}/comments", parent, id)
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("body", body))));
    }

    private ResultActions acknowledge(String parent, UUID id, User user, Map<String, Object> body) throws Exception {
        return mockMvc.perform(post("/api/{parent}/{id}/acknowledge", parent, id)
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(body)));
    }

    private String commentId(ResultActions result) throws Exception {
        String response = result.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("id").asText();
    }

    private void ageComment(String id, long minutes) {
        Instant past = Instant.now().minus(minutes, ChronoUnit.MINUTES);
        transactionTemplate.executeWithoutResult(tx -> entityManager
                .createQuery("update Comment c set c.createdAt = :past where c.id = :id")
                .setParameter("past", past)
                .setParameter("id", UUID.fromString(id))
                .executeUpdate());
    }

    private Feedback feedback(FeedbackStatus status) {
        Feedback feedback = new Feedback();
        feedback.setOwner(recruit);
        feedback.setEntryDate(LocalDate.of(2026, 12, 2));
        feedback.setSubject("Feedback " + UUID.randomUUID());
        feedback.setType(FeedbackType.SUGGESTION);
        feedback.setDetails("Details");
        feedback.setStatus(status);
        if (status.isPublished()) {
            feedback.setDepartment(recruit.getDepartment());
            feedback.setManager(recruit.getManager());
        }
        return feedbackRepository.saveAndFlush(feedback);
    }

    private AdditionalNote note(NoteStatus status) {
        AdditionalNote note = new AdditionalNote();
        note.setOwner(recruit);
        note.setEntryDate(LocalDate.of(2026, 12, 2));
        note.setTitle("Note " + UUID.randomUUID());
        note.setContent("Content");
        note.setStatus(status);
        if (status.isShared()) {
            note.setDepartment(recruit.getDepartment());
            note.setManager(recruit.getManager());
        }
        return noteRepository.saveAndFlush(note);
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
