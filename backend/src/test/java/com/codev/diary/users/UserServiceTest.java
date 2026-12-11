package com.codev.diary.users;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.codev.diary.auth.AuthService;
import com.codev.diary.auth.ForgotPasswordRequest;
import com.codev.diary.common.ConflictException;
import com.codev.diary.common.InvalidRequestException;
import com.codev.diary.common.ResourceNotFoundException;
import com.codev.diary.security.AccessScopeService;
import com.codev.diary.security.AuthenticatedUser;
import com.codev.diary.security.Role;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

class UserServiceTest {

    private UserRepository userRepository;
    private UserProfileMapper profileMapper;
    private AccessScopeService accessScopeService;
    private PasswordEncoder passwordEncoder;
    private AuthService authService;
    private UserService userService;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        profileMapper = new UserProfileMapper(userRepository);
        accessScopeService = mock(AccessScopeService.class);
        passwordEncoder = mock(PasswordEncoder.class);
        authService = mock(AuthService.class);
        userService = new UserService(
                userRepository, profileMapper, accessScopeService, passwordEncoder, authService);
    }

    @Test
    void createRecruitWithActiveManagerSetsDefaults() {
        User manager = new User("mgr@example.test", "hash", "Morgan Manager", Role.MANAGER);
        when(userRepository.existsByEmailIgnoreCase("new@example.test")).thenReturn(false);
        when(userRepository.findById(2L)).thenReturn(Optional.of(manager));
        when(passwordEncoder.encode("TempPass123")).thenReturn("encoded");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        UserProfileDto dto = userService.create(new CreateUserRequest(
                "  NEW@Example.Test ", "  New Recruit ", Role.RECRUIT, 2L, LocalDate.of(2026, 1, 15), "TempPass123"));

        assertThat(dto.email()).isEqualTo("new@example.test");
        assertThat(dto.fullName()).isEqualTo("New Recruit");
        assertThat(dto.role()).isEqualTo(Role.RECRUIT);
        assertThat(dto.managerId()).isEqualTo(2L);
        assertThat(dto.managerName()).isEqualTo("Morgan Manager");
        assertThat(dto.startDate()).isEqualTo(LocalDate.of(2026, 1, 15));
        assertThat(dto.active()).isTrue();
        assertThat(dto.mustChangePassword()).isTrue();
    }

    @Test
    void createRejectsDuplicateEmail() {
        when(userRepository.existsByEmailIgnoreCase("dup@example.test")).thenReturn(true);

        assertThatThrownBy(() -> userService.create(
                        new CreateUserRequest("dup@example.test", "Dup", Role.RECRUIT, null, null, "TempPass123")))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void createRejectsOver72BytePassword() {
        String longUtf8 = "é".repeat(37) + "a1";
        when(userRepository.existsByEmailIgnoreCase("utf8@example.test")).thenReturn(false);

        assertThatThrownBy(() -> userService.create(
                        new CreateUserRequest("utf8@example.test", "Utf8", Role.RECRUIT, null, null, longUtf8)))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void createRejectsManagerIdForNonRecruit() {
        when(userRepository.existsByEmailIgnoreCase("mgr2@example.test")).thenReturn(false);

        assertThatThrownBy(() -> userService.create(
                        new CreateUserRequest("mgr2@example.test", "Mgr", Role.MANAGER, 2L, null, "TempPass123")))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void createRejectsInactiveOrNonManagerAssignee() {
        User inactiveMgr = new User("in@example.test", "hash", "Inactive", Role.MANAGER);
        inactiveMgr.setActive(false);
        User recruit = new User("r@example.test", "hash", "Recruit", Role.RECRUIT);
        when(userRepository.existsByEmailIgnoreCase(any())).thenReturn(false);
        when(userRepository.findById(10L)).thenReturn(Optional.of(inactiveMgr));
        when(userRepository.findById(11L)).thenReturn(Optional.of(recruit));
        when(userRepository.findById(12L)).thenReturn(Optional.empty());

        for (Long badManagerId : new Long[] {10L, 11L, 12L}) {
            assertThatThrownBy(() -> userService.create(new CreateUserRequest(
                            "u@example.test", "User", Role.RECRUIT, badManagerId, null, "TempPass123")))
                    .isInstanceOf(InvalidRequestException.class);
        }
    }

    @Test
    void getChecksScopeAndLoadsUser() {
        AuthenticatedUser caller = new AuthenticatedUser(1L, "admin@example.test", "Admin", Role.ADMIN, null);
        User target = new User("r@example.test", "hash", "Recruit", Role.RECRUIT);
        when(userRepository.findById(3L)).thenReturn(Optional.of(target));

        UserProfileDto dto = userService.get(caller, 3L);

        verify(accessScopeService).requireUserAccess(caller, 3L, "User", 3L);
        assertThat(dto.email()).isEqualTo("r@example.test");
    }

    @Test
    void getPropagatesOutOfScopeNotFound() {
        AuthenticatedUser caller = new AuthenticatedUser(3L, "r@example.test", "Recruit", Role.RECRUIT, 2L);
        doThrow(ResourceNotFoundException.of("User", 1L))
                .when(accessScopeService)
                .requireUserAccess(caller, 1L, "User", 1L);

        assertThatThrownBy(() -> userService.get(caller, 1L)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void updateClearsManagerWhenPromotedAndRejectsDuplicateEmail() {
        User user = new User("r@example.test", "hash", "Recruit", Role.RECRUIT);
        user.setManagerId(2L);
        when(userRepository.findById(3L)).thenReturn(Optional.of(user));
        when(userRepository.existsByEmailIgnoreCase("other@example.test")).thenReturn(true);

        assertThatThrownBy(() -> userService.update(
                        3L, new UpdateUserRequest("other@example.test", "Recruit", Role.RECRUIT, null)))
                .isInstanceOf(ConflictException.class);

        UserProfileDto updated = userService.update(
                3L, new UpdateUserRequest("R@Example.Test", "Promoted Manager", Role.MANAGER, LocalDate.of(2026, 2, 1)));
        assertThat(updated.role()).isEqualTo(Role.MANAGER);
        assertThat(updated.managerId()).isNull();
        assertThat(updated.fullName()).isEqualTo("Promoted Manager");
    }

    @Test
    void updateBlocksDemotingLastActiveAdmin() {
        User admin = new User("admin@example.test", "hash", "Admin", Role.ADMIN);
        when(userRepository.findById(1L)).thenReturn(Optional.of(admin));
        when(userRepository.countByRoleAndActiveTrue(Role.ADMIN)).thenReturn(1L);

        assertThatThrownBy(() -> userService.update(
                        1L, new UpdateUserRequest("admin@example.test", "Admin", Role.MANAGER, null)))
                .isInstanceOf(InvalidRequestException.class);

        when(userRepository.countByRoleAndActiveTrue(Role.ADMIN)).thenReturn(2L);
        UserProfileDto demoted = userService.update(
                1L, new UpdateUserRequest("admin@example.test", "Admin", Role.MANAGER, null));
        assertThat(demoted.role()).isEqualTo(Role.MANAGER);
    }

    @Test
    void assignManagerValidatesTargetRoleAndAllowsUnassign() {
        User manager = new User("m@example.test", "hash", "Manager", Role.MANAGER);
        User recruit = new User("r@example.test", "hash", "Recruit", Role.RECRUIT);
        when(userRepository.findById(2L)).thenReturn(Optional.of(manager));
        when(userRepository.findById(3L)).thenReturn(Optional.of(recruit));

        assertThatThrownBy(() -> userService.assignManager(2L, new AssignManagerRequest(2L)))
                .isInstanceOf(InvalidRequestException.class);

        UserProfileDto assigned = userService.assignManager(3L, new AssignManagerRequest(2L));
        assertThat(assigned.managerId()).isEqualTo(2L);

        UserProfileDto unassigned = userService.assignManager(3L, new AssignManagerRequest(null));
        assertThat(unassigned.managerId()).isNull();
    }

    @Test
    void updateStatusBlocksSelfDeactivation() {
        AuthenticatedUser admin = new AuthenticatedUser(1L, "admin@example.test", "Admin", Role.ADMIN, null);
        User adminUser = new User("admin@example.test", "hash", "Admin", Role.ADMIN);
        when(userRepository.findById(1L)).thenReturn(Optional.of(adminUser));

        assertThatThrownBy(() -> userService.updateStatus(admin, 1L, new UpdateUserStatusRequest(false)))
                .isInstanceOf(InvalidRequestException.class);

        UserProfileDto keptActive = userService.updateStatus(admin, 1L, new UpdateUserStatusRequest(true));
        assertThat(keptActive.active()).isTrue();
    }

    @Test
    void changingManagerRoleOrDeactivatingManagerUnassignsRecruits() {
        AuthenticatedUser admin = new AuthenticatedUser(1L, "admin@example.test", "Admin", Role.ADMIN, null);
        User manager = new User("m@example.test", "hash", "Manager", Role.MANAGER);
        User recruit1 = new User("r1@example.test", "hash", "Recruit 1", Role.RECRUIT);
        recruit1.setManagerId(2L);
        when(userRepository.findById(2L)).thenReturn(Optional.of(manager));
        when(userRepository.findByManagerId(2L)).thenReturn(java.util.List.of(recruit1));

        userService.updateStatus(admin, 2L, new UpdateUserStatusRequest(false));
        assertThat(recruit1.getManagerId()).isNull();

        User recruit2 = new User("r2@example.test", "hash", "Recruit 2", Role.RECRUIT);
        recruit2.setManagerId(2L);
        when(userRepository.findByManagerId(2L)).thenReturn(java.util.List.of(recruit2));

        userService.update(2L, new UpdateUserRequest("m@example.test", "Manager", Role.ADMIN, null));
        assertThat(recruit2.getManagerId()).isNull();
    }

    @Test
    void triggerPasswordResetDelegatesForActiveAndRejectsInactive() {
        User active = new User("a@example.test", "hash", "Active", Role.RECRUIT);
        User inactive = new User("i@example.test", "hash", "Inactive", Role.RECRUIT);
        inactive.setActive(false);
        when(userRepository.findById(5L)).thenReturn(Optional.of(active));
        when(userRepository.findById(6L)).thenReturn(Optional.of(inactive));

        userService.triggerPasswordReset(5L);
        verify(authService).forgotPassword(new ForgotPasswordRequest("a@example.test"));

        assertThatThrownBy(() -> userService.triggerPasswordReset(6L))
                .isInstanceOf(InvalidRequestException.class);
    }
}
