package com.onboardingdiary.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.onboardingdiary.config.TimeConfig;
import com.onboardingdiary.domain.AccountStatus;
import com.onboardingdiary.domain.AdditionalNote;
import com.onboardingdiary.domain.Department;
import com.onboardingdiary.domain.Feedback;
import com.onboardingdiary.domain.FeedbackStatus;
import com.onboardingdiary.domain.FeedbackType;
import com.onboardingdiary.domain.Issue;
import com.onboardingdiary.domain.IssueSeverity;
import com.onboardingdiary.domain.IssueStatus;
import com.onboardingdiary.domain.NoteStatus;
import com.onboardingdiary.domain.Task;
import com.onboardingdiary.domain.TaskCategory;
import com.onboardingdiary.domain.TaskPriority;
import com.onboardingdiary.domain.TaskStatus;
import com.onboardingdiary.domain.User;
import com.onboardingdiary.domain.UserRole;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.context.annotation.Import;

@DataJpaTest
@Import(TimeConfig.class)
@ActiveProfiles("test")
class LiquibaseSchemaAndSeedTest {

    @Autowired
    private DepartmentRepository departmentRepository;

    @Autowired
    private TaskCategoryRepository taskCategoryRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TaskRepository taskRepository;

    @Autowired
    private IssueRepository issueRepository;

    @Autowired
    private FeedbackRepository feedbackRepository;

    @Autowired
    private AdditionalNoteRepository additionalNoteRepository;

    @Autowired
    private EntityManager entityManager;

    @Test
    void seedsEightDepartmentsAndSevenTaskCategories() {
        assertThat(departmentRepository.findByActiveTrueOrderByNameAsc())
                .hasSize(8)
                .extracting(Department::getCode)
                .containsExactlyInAnyOrder(
                        "ENGINEERING", "PRODUCT", "DESIGN", "OPERATIONS",
                        "PEOPLE_HR", "SALES", "FINANCE", "GENERAL"
                );

        assertThat(taskCategoryRepository.findByActiveTrueOrderByNameAsc())
                .hasSize(7)
                .extracting(TaskCategory::getCode)
                .containsExactlyInAnyOrder(
                        "SETUP", "TRAINING", "DOCUMENTATION", "MEETINGS",
                        "PROJECT", "HR_ADMIN", "OTHER"
                );
    }

    @Test
    void persistsAllEntitiesWithUuidAndVersionOptimisticLocking() {
        Department eng = departmentRepository.findByCode("ENGINEERING").orElseThrow();
        TaskCategory setup = taskCategoryRepository.findByCode("SETUP").orElseThrow();

        User recruit = new User();
        recruit.setEmail("alex@example.com");
        recruit.setPasswordHash("hashed");
        recruit.setName("Alex Rivera");
        recruit.setRole(UserRole.RECRUIT);
        recruit.setAccountStatus(AccountStatus.ACTIVE);
        recruit.setDepartment(eng);
        recruit.setTokensValidAfter(Instant.now());
        recruit = userRepository.saveAndFlush(recruit);

        assertThat(recruit.getId()).isNotNull();
        assertThat(recruit.getVersion()).isEqualTo(0L);
        assertThat(recruit.getCreatedAt()).isNotNull();

        Task task = new Task();
        task.setCreator(recruit);
        task.setAssignee(recruit);
        task.setEntryDate(LocalDate.of(2026, 12, 3));
        task.setTitle("Setup workstation");
        task.setDescription("Install JDK 17 and Node");
        task.setCategory(setup);
        task.setStatus(TaskStatus.DRAFT);
        task.setPriority(TaskPriority.HIGH);
        task = taskRepository.saveAndFlush(task);

        Issue issue = new Issue();
        issue.setOwner(recruit);
        issue.setEntryDate(LocalDate.of(2026, 12, 3));
        issue.setTitle("VPN timeout");
        issue.setDescription("Cannot reach staging");
        issue.setSeverity(IssueSeverity.HIGH);
        issue.setStatus(IssueStatus.DRAFT);
        issue = issueRepository.saveAndFlush(issue);

        Feedback feedback = new Feedback();
        feedback.setOwner(recruit);
        feedback.setEntryDate(LocalDate.of(2026, 12, 3));
        feedback.setSubject("Great onboarding docs");
        feedback.setType(FeedbackType.POSITIVE);
        feedback.setDetails("Setup guide was very clear.");
        feedback.setStatus(FeedbackStatus.DRAFT);
        feedback = feedbackRepository.saveAndFlush(feedback);

        AdditionalNote note = new AdditionalNote();
        note.setOwner(recruit);
        note.setEntryDate(LocalDate.of(2026, 12, 3));
        note.setTitle("Architecture glossary");
        note.setContent("Key services and terms.");
        note.setStatus(NoteStatus.PRIVATE);
        note.setTags(Set.of("architecture", "onboarding"));
        note = additionalNoteRepository.saveAndFlush(note);

        entityManager.clear();

        AdditionalNote reloadedNote = additionalNoteRepository.findById(note.getId()).orElseThrow();
        assertThat(reloadedNote.getTags()).containsExactlyInAnyOrder("architecture", "onboarding");
        assertThat(taskRepository.findById(task.getId())).isPresent();
        assertThat(issueRepository.findById(issue.getId())).isPresent();
        assertThat(feedbackRepository.findById(feedback.getId())).isPresent();

        // Verify JPA @Version optimistic locking rejects stale detached copy
        Task firstCopy = taskRepository.findById(task.getId()).orElseThrow();
        entityManager.detach(firstCopy);

        Task secondCopy = taskRepository.findById(task.getId()).orElseThrow();
        secondCopy.setTitle("Updated first");
        taskRepository.saveAndFlush(secondCopy);
        assertThat(secondCopy.getVersion()).isEqualTo(1L);

        firstCopy.setTitle("Stale update");
        assertThatThrownBy(() -> {
            taskRepository.saveAndFlush(firstCopy);
        }).isInstanceOf(ObjectOptimisticLockingFailureException.class);
    }
}
