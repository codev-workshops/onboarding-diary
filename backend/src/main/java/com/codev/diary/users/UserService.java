package com.codev.diary.users;

import com.codev.diary.auth.AuthService;
import com.codev.diary.auth.ForgotPasswordRequest;
import com.codev.diary.auth.PasswordPolicy;
import com.codev.diary.common.ConflictException;
import com.codev.diary.common.InvalidRequestException;
import com.codev.diary.common.PageResponse;
import com.codev.diary.common.ResourceNotFoundException;
import com.codev.diary.security.AccessScopeService;
import com.codev.diary.security.AuthenticatedUser;
import com.codev.diary.security.Role;
import java.nio.charset.StandardCharsets;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class UserService {

    private static final String DUPLICATE_EMAIL = "An account with this email already exists.";
    private static final String MANAGER_RECRUIT_ONLY = "Only recruits may be assigned a manager.";
    private static final String INVALID_MANAGER = "Manager must be an active user with role MANAGER.";

    private final UserRepository userRepository;
    private final UserProfileMapper profileMapper;
    private final AccessScopeService accessScopeService;
    private final PasswordEncoder passwordEncoder;
    private final AuthService authService;

    public UserService(
            UserRepository userRepository,
            UserProfileMapper profileMapper,
            AccessScopeService accessScopeService,
            PasswordEncoder passwordEncoder,
            AuthService authService) {
        this.userRepository = userRepository;
        this.profileMapper = profileMapper;
        this.accessScopeService = accessScopeService;
        this.passwordEncoder = passwordEncoder;
        this.authService = authService;
    }

    @Transactional(readOnly = true)
    public PageResponse<UserProfileDto> list(
            AuthenticatedUser caller, Role role, Boolean active, Long managerId, String q, Pageable pageable) {
        Page<User> page = userRepository.findAll(
                UserSpecifications.filter(caller, role, active, managerId, q), pageable);
        return PageResponse.from(page, profileMapper::toDto);
    }

    public UserProfileDto create(CreateUserRequest request) {
        String normalizedEmail = User.normalizeEmail(request.email());
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ConflictException(DUPLICATE_EMAIL);
        }
        if (request.temporaryPassword().getBytes(StandardCharsets.UTF_8).length > PasswordPolicy.MAX_BYTES) {
            throw InvalidRequestException.forField(
                    "temporaryPassword", "must be at most " + PasswordPolicy.MAX_BYTES + " bytes");
        }
        if (request.managerId() != null) {
            validateManagerAssignment(request.role(), request.managerId());
        }
        User user = new User(
                normalizedEmail,
                passwordEncoder.encode(request.temporaryPassword()),
                request.fullName().trim(),
                request.role());
        user.setManagerId(request.managerId());
        user.setStartDate(request.startDate());
        user.setActive(true);
        user.setMustChangePassword(true);
        return profileMapper.toDto(userRepository.save(user));
    }

    @Transactional(readOnly = true)
    public UserProfileDto get(AuthenticatedUser caller, Long id) {
        accessScopeService.requireUserAccess(caller, id, "User", id);
        return profileMapper.toDto(loadUser(id));
    }

    public UserProfileDto update(Long id, UpdateUserRequest request) {
        User user = loadUser(id);
        String normalizedEmail = User.normalizeEmail(request.email());
        if (!normalizedEmail.equals(user.getEmail()) && userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ConflictException(DUPLICATE_EMAIL);
        }
        if (user.getRole() == Role.ADMIN
                && user.isActive()
                && request.role() != Role.ADMIN
                && userRepository.countByRoleAndActiveTrue(Role.ADMIN) <= 1) {
            throw InvalidRequestException.forField("role", "Cannot demote the last active administrator.");
        }
        Role previousRole = user.getRole();
        user.setEmail(normalizedEmail);
        user.setFullName(request.fullName().trim());
        user.setRole(request.role());
        user.setStartDate(request.startDate());
        if (request.role() != Role.RECRUIT) {
            user.setManagerId(null);
        }
        if (previousRole == Role.MANAGER && request.role() != Role.MANAGER) {
            clearRecruitManagerAssignments(id);
        }
        return profileMapper.toDto(user);
    }

    public UserProfileDto assignManager(Long id, AssignManagerRequest request) {
        User user = loadUser(id);
        if (user.getRole() != Role.RECRUIT) {
            throw InvalidRequestException.forField("managerId", MANAGER_RECRUIT_ONLY);
        }
        Long managerId = request.managerId();
        if (managerId != null) {
            validateActiveManager(managerId);
        }
        user.setManagerId(managerId);
        return profileMapper.toDto(user);
    }

    public UserProfileDto updateStatus(AuthenticatedUser caller, Long id, UpdateUserStatusRequest request) {
        User user = loadUser(id);
        if (caller.id().equals(id) && Boolean.FALSE.equals(request.active())) {
            throw InvalidRequestException.forField("active", "You cannot deactivate your own account.");
        }
        user.setActive(request.active());
        if (user.getRole() == Role.MANAGER && Boolean.FALSE.equals(request.active())) {
            clearRecruitManagerAssignments(id);
        }
        return profileMapper.toDto(user);
    }

    public void triggerPasswordReset(Long id) {
        User user = loadUser(id);
        if (!user.isActive()) {
            throw new InvalidRequestException("Cannot issue a password reset for an inactive user.");
        }
        authService.forgotPassword(new ForgotPasswordRequest(user.getEmail()));
    }

    private User loadUser(Long id) {
        return userRepository.findById(id).orElseThrow(() -> ResourceNotFoundException.of("User", id));
    }

    private void clearRecruitManagerAssignments(Long managerId) {
        userRepository.findByManagerId(managerId).forEach(recruit -> recruit.setManagerId(null));
    }

    private void validateManagerAssignment(Role targetRole, Long managerId) {
        if (targetRole != Role.RECRUIT) {
            throw InvalidRequestException.forField("managerId", MANAGER_RECRUIT_ONLY);
        }
        validateActiveManager(managerId);
    }

    private void validateActiveManager(Long managerId) {
        userRepository
                .findById(managerId)
                .filter(u -> u.getRole() == Role.MANAGER && u.isActive())
                .orElseThrow(() -> InvalidRequestException.forField("managerId", INVALID_MANAGER));
    }
}
