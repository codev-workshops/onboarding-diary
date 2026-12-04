package com.onboardingdiary.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.onboardingdiary.config.BusinessTime;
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
import com.onboardingdiary.dto.AdminUpdateUserRequest;
import com.onboardingdiary.dto.CreateIssueRequest;
import com.onboardingdiary.dto.CreateTaskRequest;
import com.onboardingdiary.dto.IssueResponse;
import com.onboardingdiary.dto.TaskResponse;
import com.onboardingdiary.dto.UpdateIssueRequest;
import com.onboardingdiary.dto.UpdateProfileRequest;
import com.onboardingdiary.dto.UpdateTaskRequest;
import com.onboardingdiary.repository.DepartmentRepository;
import com.onboardingdiary.repository.IssueRepository;
import com.onboardingdiary.repository.TaskCategoryRepository;
import com.onboardingdiary.repository.TaskRepository;
import com.onboardingdiary.repository.UserRepository;
import com.onboardingdiary.security.AuthenticatedUser;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class EventTimestampsAndRecruitSinceIntegrationTest {

    @Autowired private TaskService taskService;
    @Autowired private IssueService issueService;
    @Autowired private AdminUserService adminUserService;
    @Autowired private AccountService accountService;
    @Autowired private TaskRepository taskRepository;
    @Autowired private IssueRepository issueRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private TaskCategoryRepository taskCategoryRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private BusinessTime businessTime;

    private Department engineering;
    private TaskCategory training;
    private User manager;
    private User recruit;
    private AuthenticatedUser recruitPrincipal;

    @BeforeEach
    void setUp() {
        engineering = departmentRepository.findByCode("ENGINEERING").orElseThrow();
        training = taskCategoryRepository.findByCode("TRAINING").orElseThrow();

        manager = saveUser("mgr-" + UUID.randomUUID() + "@test.local", "Manager", UserRole.MANAGER, engineering, null);
        recruit = saveUser("rec-" + UUID.randomUUID() + "@test.local", "Recruit", UserRole.RECRUIT, engineering, manager);
        recruitPrincipal = new AuthenticatedUser(
                recruit.getId(), recruit.getEmail(), recruit.getName(), recruit.getRole(),
                engineering.getId(), manager.getId());
    }

    @Test
    void taskSetsCompletedAtOnlyWhenCompleted() {
        TaskResponse draft = taskService.createTask(recruitPrincipal, new CreateTaskRequest(
                LocalDate.of(2026, 12, 1), "Setup laptop", "Install IDE",
                training.getId(), TaskPriority.MEDIUM, TaskStatus.DRAFT, null, null, null));
        assertThat(taskRepository.findById(draft.id()).orElseThrow().getCompletedAt()).isNull();

        TaskResponse todo = taskService.updateTask(recruitPrincipal, draft.id(), new UpdateTaskRequest(
                null, null, null, null, null, TaskStatus.TODO, draft.version(), null, null, null, null));
        assertThat(taskRepository.findById(todo.id()).orElseThrow().getCompletedAt()).isNull();

        TaskResponse inProgress = taskService.updateTask(recruitPrincipal, todo.id(), new UpdateTaskRequest(
                null, null, null, null, null, TaskStatus.IN_PROGRESS, todo.version(), null, null, null, null));
        assertThat(taskRepository.findById(inProgress.id()).orElseThrow().getCompletedAt()).isNull();

        Instant beforeComplete = businessTime.now();
        TaskResponse completed = taskService.updateTask(recruitPrincipal, inProgress.id(), new UpdateTaskRequest(
                null, null, null, null, null, TaskStatus.COMPLETED, inProgress.version(), null, null, null, null));
        Task saved = taskRepository.findById(completed.id()).orElseThrow();
        assertThat(saved.getCompletedAt()).isNotNull().isAfterOrEqualTo(beforeComplete);
    }

    @Test
    void issueSetsPublishedAtAndResolvedAtAcrossLifecycle() {
        // Draft -> Open -> Resolved
        IssueResponse draft = issueService.createIssue(recruitPrincipal, new CreateIssueRequest(
                LocalDate.of(2026, 12, 1), "VPN access", "Cannot connect", IssueSeverity.HIGH, IssueStatus.DRAFT));
        Issue draftEntity = issueRepository.findById(draft.id()).orElseThrow();
        assertThat(draftEntity.getPublishedAt()).isNull();
        assertThat(draftEntity.getResolvedAt()).isNull();

        Instant beforePublish = businessTime.now();
        IssueResponse open = issueService.updateIssue(recruitPrincipal, draft.id(), new UpdateIssueRequest(
                null, null, null, null, IssueStatus.OPEN, null, draft.version()));
        Issue openEntity = issueRepository.findById(open.id()).orElseThrow();
        assertThat(openEntity.getPublishedAt()).isNotNull().isAfterOrEqualTo(beforePublish);
        assertThat(openEntity.getResolvedAt()).isNull();

        Instant publishedAt = openEntity.getPublishedAt();
        IssueResponse resolved = issueService.updateIssue(recruitPrincipal, open.id(), new UpdateIssueRequest(
                null, null, null, null, IssueStatus.RESOLVED, "IT enabled VPN", open.version()));
        Issue resolvedEntity = issueRepository.findById(resolved.id()).orElseThrow();
        assertThat(resolvedEntity.getPublishedAt()).isEqualTo(publishedAt);
        assertThat(resolvedEntity.getResolvedAt()).isNotNull().isAfterOrEqualTo(publishedAt);

        // Created directly as OPEN sets publishedAt immediately
        Instant beforeDirect = businessTime.now();
        IssueResponse directOpen = issueService.createIssue(recruitPrincipal, new CreateIssueRequest(
                LocalDate.of(2026, 12, 2), "Badge broken", "Door reader fails", IssueSeverity.MEDIUM, IssueStatus.OPEN));
        Issue directEntity = issueRepository.findById(directOpen.id()).orElseThrow();
        assertThat(directEntity.getPublishedAt()).isNotNull().isAfterOrEqualTo(beforeDirect);
        assertThat(directEntity.getResolvedAt()).isNull();
    }

    @Test
    void recruitSinceSetOnceOnFirstRecruitRoleAndNeverOverwritten() {
        User pending = saveUser("new-" + UUID.randomUUID() + "@test.local", "New User", UserRole.PENDING, null, null);
        assertThat(pending.getRecruitSince()).isNull();

        LocalDate expectedToday = businessTime.today();
        var promoted = adminUserService.updateUser(pending.getId(), new AdminUpdateUserRequest(
                UserRole.RECRUIT, engineering.getId(), manager.getId(), pending.getVersion()));
        User afterPromote = userRepository.findById(pending.getId()).orElseThrow();
        assertThat(afterPromote.getRecruitSince()).isEqualTo(expectedToday);

        // Profile edit of start_date must not change recruit_since
        UpdateProfileRequest profileReq = new UpdateProfileRequest();
        profileReq.setName("New User Updated");
        profileReq.setStartDate(LocalDate.of(2020, 1, 15));
        profileReq.setVersion(promoted.version());
        accountService.updateProfile(pending.getId(), profileReq);
        User afterProfile = userRepository.findById(pending.getId()).orElseThrow();
        assertThat(afterProfile.getStartDate()).isEqualTo(LocalDate.of(2020, 1, 15));
        assertThat(afterProfile.getRecruitSince()).isEqualTo(expectedToday);

        // Simulate an earlier recruit_since and verify role change to MANAGER and back to RECRUIT preserves it
        LocalDate originalCohort = LocalDate.of(2025, 5, 10);
        afterProfile.setRecruitSince(originalCohort);
        userRepository.saveAndFlush(afterProfile);
        User reloaded = userRepository.findById(pending.getId()).orElseThrow();

        var asManager = adminUserService.updateUser(reloaded.getId(), new AdminUpdateUserRequest(
                UserRole.MANAGER, engineering.getId(), null, reloaded.getVersion()));
        assertThat(userRepository.findById(reloaded.getId()).orElseThrow().getRecruitSince())
                .isEqualTo(originalCohort);

        adminUserService.updateUser(reloaded.getId(), new AdminUpdateUserRequest(
                UserRole.RECRUIT, engineering.getId(), manager.getId(), asManager.version()));
        assertThat(userRepository.findById(reloaded.getId()).orElseThrow().getRecruitSince())
                .isEqualTo(originalCohort);
    }

    private User saveUser(String email, String name, UserRole role, Department dept, User mgr) {
        User u = new User();
        u.setEmail(email);
        u.setName(name);
        u.setPasswordHash(passwordEncoder.encode("Password123!"));
        u.setRole(role);
        u.setAccountStatus(AccountStatus.ACTIVE);
        u.setDepartment(dept);
        u.setManager(mgr);
        return userRepository.saveAndFlush(u);
    }
}
