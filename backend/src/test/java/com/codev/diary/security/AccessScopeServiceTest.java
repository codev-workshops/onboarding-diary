package com.codev.diary.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.codev.diary.common.ResourceNotFoundException;
import com.codev.diary.users.User;
import com.codev.diary.users.UserRepository;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class AccessScopeServiceTest {

    @Autowired
    private AccessScopeService scopes;

    @Autowired
    private UserRepository users;

    private AuthenticatedUser admin;
    private AuthenticatedUser manager;
    private AuthenticatedUser otherManager;
    private AuthenticatedUser recruit;
    private User unassigned;

    @BeforeEach
    void setUp() {
        admin = AuthenticatedUser.from(users.findByEmailIgnoreCase("admin@onboarding.local").orElseThrow());
        manager = AuthenticatedUser.from(users.findByEmailIgnoreCase("MANAGER@onboarding.local").orElseThrow());
        recruit = AuthenticatedUser.from(users.findByEmailIgnoreCase("recruit@onboarding.local").orElseThrow());
        otherManager = AuthenticatedUser.from(users.save(new User(unique(), "hash", "Other Manager", Role.MANAGER)));
        unassigned = users.save(new User(unique(), "hash", "Unassigned", Role.RECRUIT));
    }

    private static String unique() {
        return "scope-" + UUID.randomUUID() + "@example.test";
    }

    @Test
    void adminSeesEverything() {
        AccessScope scope = scopes.scopeFor(admin);
        assertThat(scope.all()).isTrue();
        assertThat(scope.includes(unassigned.getId())).isTrue();
        assertThat(scopes.canAccessUser(admin, unassigned.getId())).isTrue();
    }

    @Test
    void managerSeesSelfAndAssignedRecruitsOnly() {
        AccessScope scope = scopes.scopeFor(manager);
        assertThat(scope.all()).isFalse();
        assertThat(scope.userIds()).contains(manager.id(), recruit.id()).doesNotContain(unassigned.getId());
        assertThat(scopes.canAccessUser(manager, recruit.id())).isTrue();
        assertThat(scopes.canAccessUser(manager, manager.id())).isTrue();
        assertThat(scopes.canAccessUser(manager, unassigned.getId())).isFalse();
        assertThat(scopes.canAccessUser(otherManager, recruit.id())).isFalse();
    }

    @Test
    void recruitSeesOnlySelf() {
        AccessScope scope = scopes.scopeFor(recruit);
        assertThat(scope.userIds()).containsExactly(recruit.id());
        assertThat(scopes.canAccessUser(recruit, recruit.id())).isTrue();
        assertThat(scopes.canAccessUser(recruit, manager.id())).isFalse();
        assertThat(scopes.canAccessUser(recruit, unassigned.getId())).isFalse();
    }

    @Test
    void outOfScopeRecordsAreNotFound() {
        record Entry(Long ownerId) {}
        Entry own = new Entry(recruit.id());
        assertThat(scopes.requireInScope(manager, own, Entry::ownerId, "Task", 1)).isSameAs(own);
        assertThatThrownBy(() -> scopes.requireInScope(recruit, new Entry(unassigned.getId()), Entry::ownerId, "Task", 2))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Task 2 was not found.");
        assertThatThrownBy(() -> scopes.requireUserAccess(otherManager, recruit.id(), "User", recruit.id()))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void repositoryHelpers() {
        assertThat(users.findByManagerId(manager.id())).extracting(User::getId).contains(recruit.id());
        assertThat(users.findByManagerId(manager.id(), PageRequest.of(0, 10)).getTotalElements()).isGreaterThanOrEqualTo(1);
        assertThat(users.findByRole(Role.ADMIN, PageRequest.of(0, 10)).getContent())
                .extracting(User::getEmail)
                .contains("admin@onboarding.local");
        assertThat(recruit.isRecruit()).isTrue();
        assertThat(recruit.getName()).isEqualTo("recruit@onboarding.local");
        assertThat(manager.isManager()).isTrue();
        assertThat(admin.isAdmin()).isTrue();
    }
}
