package com.codev.onboardingdiary.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.codev.onboardingdiary.issue.Issue;
import com.codev.onboardingdiary.issue.IssueCategory;
import com.codev.onboardingdiary.issue.IssueRepository;
import com.codev.onboardingdiary.issue.IssueSeverity;
import com.codev.onboardingdiary.issue.IssueStatus;
import com.codev.onboardingdiary.task.Task;
import com.codev.onboardingdiary.task.TaskRepository;
import com.codev.onboardingdiary.task.TaskStatus;
import com.codev.onboardingdiary.user.Role;
import com.codev.onboardingdiary.user.User;
import com.codev.onboardingdiary.user.UserRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;

@DataJpaTest
class RepositoryTest {

    @Autowired
    UserRepository users;
    @Autowired
    TaskRepository tasks;
    @Autowired
    IssueRepository issues;

    User manager;
    User recruit;
    final LocalDate today = LocalDate.of(2026, 11, 28);

    @BeforeEach
    void setUp() {
        manager = users.save(new User("mgr", "mgr@example.com", "{noop}x", "Manager One", Role.MANAGER));
        recruit = new User("rec", "rec@example.com", "{noop}x", "Recruit One", Role.NEW_RECRUIT);
        recruit.setManager(manager);
        users.save(recruit);
    }

    private Task task(LocalDate date, TaskStatus status) {
        Task t = new Task();
        t.setRecruit(recruit);
        t.setTitle("t");
        t.setTaskDate(date);
        t.changeStatus(status);
        return tasks.save(t);
    }

    @Test
    void schemaConstraintsAndLookups() {
        assertThat(users.findByUsername("rec")).isPresent();
        assertThat(users.existsByEmailAndIdNot("rec@example.com", manager.getId())).isTrue();
        assertThat(users.findByManager_IdOrderByFullNameAsc(manager.getId())).extracting(User::getUsername).containsExactly("rec");
        assertThat(users.countRecruitsPerManager()).hasSize(1);
        assertThat(users.countByRoleAndManagerIsNull(Role.NEW_RECRUIT)).isZero();
        org.junit.jupiter.api.Assertions.assertThrows(DataIntegrityViolationException.class, () ->
                users.saveAndFlush(new User("rec2", "rec@example.com", "{noop}x", "Dup", Role.NEW_RECRUIT)));
    }

    @Test
    void taskCountsAndRecentActivity() {
        task(today.minusDays(1), TaskStatus.COMPLETED);
        task(today, TaskStatus.IN_PROGRESS);
        task(today.plusDays(5), TaskStatus.PLANNED);
        assertThat(tasks.countByRecruitIdAndStatus(recruit.getId(), TaskStatus.COMPLETED)).isEqualTo(1);
        assertThat(tasks.countByRecruitIdInAndStatusAndTaskDateBetween(List.of(recruit.getId()), TaskStatus.COMPLETED,
                today.minusDays(6), today)).isEqualTo(1);
        assertThat(tasks.lastEntryDate(recruit.getId(), today)).isEqualTo(today);
        assertThat(tasks.findRecent(List.of(recruit.getId()), today, PageRequest.of(0, 10))).hasSize(2);
        assertThat(tasks.findByRecruitIdAndTaskDateBetweenOrderByTaskDateAscCreatedAtAsc(recruit.getId(),
                today.minusDays(1), today.plusDays(5))).hasSize(3);
    }

    @Test
    void issueCounts() {
        Issue i = new Issue();
        i.setRecruit(recruit);
        i.setTitle("blocked");
        i.setIssueDate(today);
        i.setCategory(IssueCategory.ACCESS);
        i.setSeverity(IssueSeverity.CRITICAL);
        issues.save(i);
        assertThat(issues.countByRecruitIdInAndStatusNotAndSeverityIn(List.of(recruit.getId()), IssueStatus.RESOLVED,
                Set.of(IssueSeverity.HIGH, IssueSeverity.CRITICAL))).isEqualTo(1);
        assertThat(issues.lastEntryDate(recruit.getId())).isEqualTo(today);
    }
}
