package com.onboardingdiary.service;

import com.onboardingdiary.dto.AdminUserDetailResponse;
import com.onboardingdiary.mapper.UserMapper;
import com.onboardingdiary.config.BusinessTime;
import com.onboardingdiary.domain.EmailVerification;
import com.onboardingdiary.dto.AdminSetPasswordRequest;
import com.onboardingdiary.exception.BadRequestException;
import com.onboardingdiary.exception.CommittingApiException;
import com.onboardingdiary.repository.EmailVerificationRepository;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.security.crypto.password.PasswordEncoder;
import com.onboardingdiary.domain.AccountStatus;
import com.onboardingdiary.domain.Department;
import com.onboardingdiary.domain.FeedbackStatus;
import com.onboardingdiary.domain.IssueStatus;
import com.onboardingdiary.domain.NoteStatus;
import com.onboardingdiary.domain.TaskStatus;
import com.onboardingdiary.domain.User;
import com.onboardingdiary.domain.UserRole;
import com.onboardingdiary.dto.AdminUpdateUserRequest;
import com.onboardingdiary.dto.AdminUserResponse;
import com.onboardingdiary.dto.DisableUserRequest;
import com.onboardingdiary.dto.EnableUserRequest;
import com.onboardingdiary.dto.PageResponse;
import com.onboardingdiary.dto.PaginationUtils;
import com.onboardingdiary.exception.ConflictException;
import com.onboardingdiary.exception.NotFoundException;
import com.onboardingdiary.repository.AdditionalNoteRepository;
import com.onboardingdiary.repository.DepartmentRepository;
import com.onboardingdiary.repository.FeedbackRepository;
import com.onboardingdiary.repository.IssueRepository;
import com.onboardingdiary.repository.TaskRepository;
import com.onboardingdiary.repository.UserRepository;
import com.onboardingdiary.repository.UserTotpRepository;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class AdminUserService {

    public static final Duration TEMP_PASSWORD_TTL = Duration.ofHours(24);

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "name", "email", "role", "accountStatus", "createdAt"
    );
    private static final List<TaskStatus> OPEN_TASK_STATUSES = List.of(TaskStatus.TODO, TaskStatus.IN_PROGRESS, TaskStatus.BLOCKED);
    private static final List<IssueStatus> OPEN_ISSUE_STATUSES = List.of(IssueStatus.OPEN, IssueStatus.IN_PROGRESS);
    private static final List<FeedbackStatus> OPEN_FEEDBACK_STATUSES = List.of(FeedbackStatus.SUBMITTED);
    private static final List<NoteStatus> OPEN_NOTE_STATUSES = List.of(NoteStatus.SHARED_WITH_MANAGER);

    private final UserRepository userRepository;
    private final BusinessTime businessTime;
    private final UserMapper userMapper;
    private final DepartmentRepository departmentRepository;
    private final TaskRepository taskRepository;
    private final IssueRepository issueRepository;
    private final FeedbackRepository feedbackRepository;
    private final AdditionalNoteRepository additionalNoteRepository;
    private final UserTotpRepository userTotpRepository;
    private final EmailVerificationRepository emailVerificationRepository;
    private final EmailVerificationService emailVerificationService;
    private final TwoFactorService twoFactorService;
    private final ChecklistGenerationService checklistGenerationService;
    private final PasswordEncoder passwordEncoder;

    @Transactional(readOnly = true)
    public PageResponse<AdminUserResponse> listUsers(
            String query,
            List<UserRole> roles,
            List<AccountStatus> statuses,
            UUID departmentId,
            Pageable pageable
    ) {
        Pageable sanitized = PaginationUtils.sanitize(
                pageable,
                ALLOWED_SORT_FIELDS,
                Sort.by(Sort.Direction.DESC, "createdAt")
        );

        Specification<User> spec = (root, cq, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (query != null && !query.isBlank()) {
                String pattern = "%" + query.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("name")), pattern),
                        cb.like(cb.lower(root.get("email")), pattern)
                ));
            }
            if (roles != null && !roles.isEmpty()) {
                predicates.add(root.get("role").in(roles));
            }
            if (statuses != null && !statuses.isEmpty()) {
                predicates.add(root.get("accountStatus").in(statuses));
            }
            if (departmentId != null) {
                predicates.add(cb.equal(root.get("department").get("id"), departmentId));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<User> page = userRepository.findAll(spec, sanitized);
        Set<UUID> enrolled = page.isEmpty()
                ? Set.of()
                : new HashSet<>(userTotpRepository.findEnrolledUserIds(page.map(User::getId).getContent()));
        List<UUID> unverifiedIds = page.stream()
                .filter(u -> u.getRole() == UserRole.EMAIL_VERIFICATION).map(User::getId).toList();
        Map<UUID, Instant> deadlines = unverifiedIds.isEmpty() ? Map.of()
                : emailVerificationRepository.findByUserIdIn(unverifiedIds).stream()
                        .collect(Collectors.toMap(EmailVerification::getUserId, EmailVerification::getExpiresAt));
        return PageResponse.from(page.map(u ->
                toAdminUserResponse(u, enrolled.contains(u.getId()), deadlines.get(u.getId()))));
    }

    @Transactional(readOnly = true)
    public AdminUserDetailResponse getUserDetail(UUID userId) {
        User user = userRepository.findWithRelationsById(userId)
                .orElseThrow(() -> new NotFoundException("USER_NOT_FOUND", "User account not found."));
        Integer sentToday = null;
        if (user.getRole() == UserRole.EMAIL_VERIFICATION) {
            sentToday = emailVerificationRepository.findByUserId(userId)
                    .map(v -> businessTime.today().equals(v.getSendsDay()) ? v.getSendsToday() : 0)
                    .orElse(0);
        }
        Instant revokedAt = user.getTokensValidAfter() != null && user.getCreatedAt() != null
                && user.getTokensValidAfter().isAfter(user.getCreatedAt().plusSeconds(1))
                ? user.getTokensValidAfter() : null;
        boolean tempPending = user.isMustChangePassword();
        return new AdminUserDetailResponse(
                toAdminUserResponse(user),
                user.getLastLoginAt(),
                user.getEmailVerifiedAt(),
                user.getPasswordChangedAt(),
                tempPending,
                tempPending ? user.getTempPasswordExpiresAt() : null,
                revokedAt,
                userMapper.twoFactorStatus(user),
                sentToday
        );
    }

    /** US-45: Admin resend shares the user's limits. */
    @Transactional(rollbackFor = Exception.class)
    public void resendVerification(UUID userId) {
        emailVerificationService.resend(userRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new NotFoundException("USER_NOT_FOUND", "User account not found.")));
    }

    /** US-45: only accounts that never verified (and so own no diary data) can be deleted. */
    @Transactional(rollbackFor = Exception.class)
    public void deleteUnverifiedUser(UUID userId) {
        User user = userRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new NotFoundException("USER_NOT_FOUND", "User account not found."));
        if (user.getRole() != UserRole.EMAIL_VERIFICATION) {
            throw new ConflictException("USER_DELETE_NOT_ALLOWED",
                    "Only accounts awaiting email verification can be deleted.");
        }
        userRepository.delete(user);
        userRepository.flush();
        log.info("Admin deleted unverified account {}", userId);
    }

    /** US-51: temporary password, valid 24 h, forced change at next sign-in; sessions revoked, TOTP kept. */
    @Transactional(rollbackFor = Exception.class, noRollbackFor = CommittingApiException.class)
    public void setTemporaryPassword(UUID adminId, UUID targetId, AdminSetPasswordRequest request) {
        if (adminId.equals(targetId)) {
            throw new ConflictException("PASSWORD_SET_NOT_ALLOWED",
                    "You can't set your own password here. Use Change password on your Account page.");
        }
        if (request.newPassword().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new BadRequestException("PASSWORD_TOO_LONG", "Password must not exceed 72 bytes.");
        }
        User admin = twoFactorService.loadActor(adminId);
        User target = userRepository.findByIdForUpdate(targetId)
                .orElseThrow(() -> new NotFoundException("USER_NOT_FOUND", "User account not found."));
        if (target.getRole() == UserRole.EMAIL_VERIFICATION) {
            throw new ConflictException("PASSWORD_SET_NOT_ALLOWED",
                    "A password can't be set for an account that hasn't verified its email address.");
        }
        twoFactorService.requireAdminReauthentication(admin, request.code(), request.recoveryCode(), request.password());
        Instant now = businessTime.now();
        target.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        target.setMustChangePassword(true);
        target.setTempPasswordExpiresAt(now.plus(TEMP_PASSWORD_TTL));
        target.setPasswordChangedAt(now);
        target.setTokensValidAfter(now.plusMillis(1));
        userRepository.saveAndFlush(target);
        log.info("Admin {} set a temporary password for user {}", adminId, targetId);
    }

    @Transactional(rollbackFor = Exception.class)
    public AdminUserResponse updateUser(UUID userId, AdminUpdateUserRequest request) {
        // Lock recruit/user row FIRST before any checklist locks (ADR-33).
        userRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new NotFoundException("USER_NOT_FOUND", "User account not found."));
        User user = userRepository.findWithRelationsById(userId)
                .orElseThrow(() -> new NotFoundException("USER_NOT_FOUND", "User account not found."));

        checkVersion(user, request.version());

        if (user.getRole() == UserRole.EMAIL_VERIFICATION || request.role() == UserRole.EMAIL_VERIFICATION) {
            throw new ConflictException("EMAIL_NOT_VERIFIED",
                    "This account hasn't verified its email address yet, so a role can't be assigned.");
        }

        // Guard: cannot demote the last active ADMIN
        if (user.getRole() == UserRole.ADMIN
                && user.getAccountStatus() == AccountStatus.ACTIVE
                && request.role() != UserRole.ADMIN) {
            ensureNotLastActiveAdmin();
        }

        // Guard: active MANAGER with active recruits cannot change role or move departments without reassigning first
        UUID currentDeptId = user.getDepartment() != null ? user.getDepartment().getId() : null;
        if (user.getRole() == UserRole.MANAGER
                && user.getAccountStatus() == AccountStatus.ACTIVE
                && (request.role() != UserRole.MANAGER || !Objects.equals(currentDeptId, request.departmentId()))) {
            long reportCount = userRepository.countByManagerIdAndRoleAndAccountStatus(
                    user.getId(), UserRole.RECRUIT, AccountStatus.ACTIVE
            );
            if (reportCount > 0) {
                throw new ConflictException(
                        "MANAGER_HAS_ACTIVE_REPORTS",
                        "This manager currently has active recruits. Reassign their recruits before changing their role or department."
                );
            }
        }

        Department resolvedDepartment = resolveDepartment(request.role(), request.departmentId());
        if (resolvedDepartment != null && !resolvedDepartment.isActive() && !sameId(user.getDepartment(), resolvedDepartment)) {
            throw new BadRequestException("DEPARTMENT_INACTIVE", "Selected department is inactive.");
        }
        UserRole previousRole = user.getRole();
        User previousManager = user.getManager();
        Department previousDepartment = user.getDepartment();
        boolean hadDeptAndManagerAsRecruit = previousRole == UserRole.RECRUIT
                && previousDepartment != null
                && previousManager != null;

        User resolvedManager = null;
        if (request.role() == UserRole.RECRUIT) {
            if (request.managerId() != null) {
                resolvedManager = validateExplicitManager(user.getId(), resolvedDepartment.getId(), request.managerId());
            } else {
                resolvedManager = selectLeastLoadedManager(resolvedDepartment.getId(), user.getId());
            }
        }

        user.setRole(request.role());
        if (request.role() == UserRole.RECRUIT && user.getRecruitSince() == null) {
            user.setRecruitSince(businessTime.today());
        }
        user.setDepartment(resolvedDepartment);
        user.setManager(resolvedManager);
        userRepository.saveAndFlush(user);

        boolean bulkModified = false;

        // If recruit's manager or department changed, re-stamp their non-closed published records
        if (request.role() == UserRole.RECRUIT
                && (!sameId(previousManager, resolvedManager) || !sameId(previousDepartment, resolvedDepartment))) {
            reassignOpenRecordsForRecruits(List.of(user.getId()), resolvedManager, resolvedDepartment);
            bulkModified = true;
        }

        // US-68: AUTO checklists run when a Recruit first has both a department and a Manager
        if (request.role() == UserRole.RECRUIT
                && user.getAccountStatus() == AccountStatus.ACTIVE
                && resolvedDepartment != null
                && resolvedManager != null
                && !hadDeptAndManagerAsRecruit) {
            checklistGenerationService.runAutoChecklists(user);
        }

        // If user is now an active MANAGER in a department, auto-claim unassigned active recruits in that department
        if (request.role() == UserRole.MANAGER
                && user.getAccountStatus() == AccountStatus.ACTIVE
                && resolvedDepartment != null) {
            if (autoClaimUnassignedRecruits(user, resolvedDepartment)) {
                bulkModified = true;
            }
        }

        User fresh = bulkModified
                ? userRepository.findWithRelationsById(userId).orElseThrow()
                : user;
        return toAdminUserResponse(fresh);
    }

    @Transactional(rollbackFor = Exception.class)
    public AdminUserResponse disableUser(UUID userId, DisableUserRequest request) {
        userRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new NotFoundException("USER_NOT_FOUND", "User account not found."));
        User user = userRepository.findWithRelationsById(userId)
                .orElseThrow(() -> new NotFoundException("USER_NOT_FOUND", "User account not found."));

        checkVersion(user, request.version());

        if (user.getAccountStatus() == AccountStatus.DISABLED) {
            throw new ConflictException("ALREADY_DISABLED", "This user account is already disabled.");
        }

        if (user.getRole() == UserRole.ADMIN) {
            ensureNotLastActiveAdmin();
        }

        boolean bulkModified = false;
        if (user.getRole() == UserRole.MANAGER) {
            List<User> directReports = userRepository.findByManagerIdAndRoleAndAccountStatus(
                    user.getId(), UserRole.RECRUIT, AccountStatus.ACTIVE
            );
            if (!directReports.isEmpty()) {
                if (request.replacementManagerId() == null) {
                    throw new BadRequestException(
                            "REPLACEMENT_MANAGER_REQUIRED",
                            "A replacement manager from the same department is required to disable a manager with active recruits."
                    );
                }
                if (user.getDepartment() == null) {
                    throw new BadRequestException(
                            "INVALID_REPLACEMENT_MANAGER",
                            "Cannot hand over recruits because the manager has no assigned department."
                    );
                }
                User replacement = validateExplicitManager(
                        user.getId(),
                        user.getDepartment().getId(),
                        request.replacementManagerId()
                );

                for (User recruit : directReports) {
                    recruit.setManager(replacement);
                }
                userRepository.saveAll(directReports);

                taskRepository.reassignManagerForStatuses(user.getId(), replacement, OPEN_TASK_STATUSES);
                issueRepository.reassignManagerForStatuses(user.getId(), replacement, OPEN_ISSUE_STATUSES);
                feedbackRepository.reassignManagerForStatuses(user.getId(), replacement, OPEN_FEEDBACK_STATUSES);
                additionalNoteRepository.reassignManagerForStatuses(user.getId(), replacement, OPEN_NOTE_STATUSES);
                bulkModified = true;
            }
        }

        // Reload if bulk @Modifying cleared the persistence context before updating user
        User target = bulkModified
                ? userRepository.findWithRelationsById(userId).orElseThrow()
                : user;

        target.setAccountStatus(AccountStatus.DISABLED);
        target.setTokensValidAfter(businessTime.now().plusMillis(1));
        User saved = userRepository.saveAndFlush(target);
        return toAdminUserResponse(saved);
    }

    @Transactional(rollbackFor = Exception.class)
    public AdminUserResponse enableUser(UUID userId, EnableUserRequest request) {
        User user = userRepository.findWithRelationsById(userId)
                .orElseThrow(() -> new NotFoundException("USER_NOT_FOUND", "User account not found."));

        checkVersion(user, request.version());

        if (user.getAccountStatus() == AccountStatus.ACTIVE) {
            throw new ConflictException("ALREADY_ACTIVE", "This user account is already active.");
        }

        user.setAccountStatus(AccountStatus.ACTIVE);

        boolean bulkModified = false;
        if (user.getRole() == UserRole.RECRUIT && user.getDepartment() != null) {
            User currentManager = user.getManager();
            boolean managerInvalid = currentManager == null
                    || currentManager.getAccountStatus() != AccountStatus.ACTIVE
                    || currentManager.getRole() != UserRole.MANAGER
                    || currentManager.getDepartment() == null
                    || !user.getDepartment().getId().equals(currentManager.getDepartment().getId());
            if (managerInvalid) {
                User replacement = selectLeastLoadedManager(user.getDepartment().getId(), user.getId());
                user.setManager(replacement);
                userRepository.saveAndFlush(user);
                reassignOpenRecordsForRecruits(List.of(user.getId()), replacement, user.getDepartment());
                bulkModified = true;
                if (replacement != null) {
                    checklistGenerationService.runAutoChecklists(user);
                }
            } else {
                userRepository.saveAndFlush(user);
                checklistGenerationService.runAutoChecklists(user);
            }
        } else {
            userRepository.saveAndFlush(user);
        }

        if (user.getRole() == UserRole.MANAGER && user.getDepartment() != null) {
            if (autoClaimUnassignedRecruits(user, user.getDepartment())) {
                bulkModified = true;
            }
        }

        User fresh = bulkModified
                ? userRepository.findWithRelationsById(userId).orElseThrow()
                : user;
        return toAdminUserResponse(fresh);
    }

    private void checkVersion(User user, Long expectedVersion) {
        if (!expectedVersion.equals(user.getVersion())) {
            throw new ConflictException(
                    "OPTIMISTIC_LOCK_CONFLICT",
                    "This user record was updated elsewhere. Reload the latest version before saving."
            );
        }
    }

    private void ensureNotLastActiveAdmin() {
        List<User> activeAdmins = userRepository.findByRoleAndAccountStatusForUpdate(
                UserRole.ADMIN, AccountStatus.ACTIVE
        );
        if (activeAdmins.size() <= 1) {
            throw new ConflictException(
                    "LAST_ADMIN_GUARD",
                    "Cannot demote or disable the last active administrator."
            );
        }
    }

    private Department resolveDepartment(UserRole role, UUID departmentId) {
        if (role == UserRole.RECRUIT || role == UserRole.MANAGER) {
            if (departmentId == null) {
                throw new BadRequestException(
                        "DEPARTMENT_REQUIRED",
                        "A department must be assigned for Recruit and Manager accounts."
                );
            }
            return departmentRepository.findById(departmentId)
                    .orElseThrow(() -> new BadRequestException("DEPARTMENT_NOT_FOUND", "Selected department does not exist."));
        }
        if (departmentId == null) {
            return null;
        }
        return departmentRepository.findById(departmentId)
                .orElseThrow(() -> new BadRequestException("DEPARTMENT_NOT_FOUND", "Selected department does not exist."));
    }

    private User validateExplicitManager(UUID targetUserId, UUID departmentId, UUID managerId) {
        if (targetUserId.equals(managerId)) {
            throw new BadRequestException(
                    "INVALID_MANAGER_ASSIGNMENT",
                    "A user cannot be assigned as their own manager."
            );
        }
        userRepository.findByIdForUpdate(managerId)
                .orElseThrow(() -> new BadRequestException(
                        "INVALID_MANAGER_ASSIGNMENT",
                        "Selected manager does not exist."
                ));
        User manager = userRepository.findWithRelationsById(managerId)
                .orElseThrow(() -> new BadRequestException(
                        "INVALID_MANAGER_ASSIGNMENT",
                        "Selected manager does not exist."
                ));
        if (manager.getAccountStatus() != AccountStatus.ACTIVE
                || manager.getRole() != UserRole.MANAGER
                || manager.getDepartment() == null
                || !departmentId.equals(manager.getDepartment().getId())) {
            throw new BadRequestException(
                    "INVALID_MANAGER_ASSIGNMENT",
                    "Selected manager must be an active Manager in the same department."
            );
        }
        return manager;
    }

    private User selectLeastLoadedManager(UUID departmentId, UUID excludedUserId) {
        List<User> candidates = userRepository.findByDepartmentIdAndRoleAndAccountStatus(
                departmentId, UserRole.MANAGER, AccountStatus.ACTIVE
        );
        User selected = null;
        long minReports = Long.MAX_VALUE;
        for (User candidate : candidates) {
            if (candidate.getId().equals(excludedUserId)) {
                continue;
            }
            long count = userRepository.countByManagerIdAndRoleAndAccountStatus(
                    candidate.getId(), UserRole.RECRUIT, AccountStatus.ACTIVE
            );
            if (count < minReports) {
                minReports = count;
                selected = candidate;
            }
        }
        if (selected == null) {
            return null;
        }
        User locked = userRepository.findByIdForUpdate(selected.getId()).orElse(null);
        if (locked == null
                || locked.getAccountStatus() != AccountStatus.ACTIVE
                || locked.getRole() != UserRole.MANAGER
                || locked.getDepartment() == null
                || !departmentId.equals(locked.getDepartment().getId())) {
            return null;
        }
        return locked;
    }

    private boolean autoClaimUnassignedRecruits(User manager, Department department) {
        List<User> unassigned = userRepository.findByDepartmentIdAndRoleAndAccountStatusAndManagerIsNull(
                department.getId(), UserRole.RECRUIT, AccountStatus.ACTIVE
        );
        if (unassigned.isEmpty()) {
            return false;
        }
        List<UUID> recruitIds = new ArrayList<>();
        for (User recruit : unassigned) {
            recruit.setManager(manager);
            recruitIds.add(recruit.getId());
        }
        userRepository.saveAll(unassigned);
        userRepository.flush();
        reassignOpenRecordsForRecruits(recruitIds, manager, department);
        for (User recruit : unassigned) {
            checklistGenerationService.runAutoChecklists(recruit);
        }
        return true;
    }

    private void reassignOpenRecordsForRecruits(List<UUID> recruitIds, User manager, Department department) {
        if (recruitIds.isEmpty()) {
            return;
        }
        taskRepository.reassignManagerAndDepartmentForAssignees(recruitIds, manager, department, OPEN_TASK_STATUSES);
        issueRepository.reassignManagerAndDepartmentForOwners(recruitIds, manager, department, OPEN_ISSUE_STATUSES);
        feedbackRepository.reassignManagerAndDepartmentForOwners(recruitIds, manager, department, OPEN_FEEDBACK_STATUSES);
        additionalNoteRepository.reassignManagerAndDepartmentForOwners(recruitIds, manager, department, OPEN_NOTE_STATUSES);
    }

    private boolean sameId(User a, User b) {
        return Objects.equals(a != null ? a.getId() : null, b != null ? b.getId() : null);
    }

    private boolean sameId(Department a, Department b) {
        return Objects.equals(a != null ? a.getId() : null, b != null ? b.getId() : null);
    }

    private AdminUserResponse toAdminUserResponse(User user) {
        Instant deadline = user.getRole() == UserRole.EMAIL_VERIFICATION
                ? emailVerificationRepository.findByUserId(user.getId()).map(EmailVerification::getExpiresAt).orElse(null)
                : null;
        return toAdminUserResponse(
                user, !userTotpRepository.findEnrolledUserIds(List.of(user.getId())).isEmpty(), deadline);
    }

    private AdminUserResponse toAdminUserResponse(User user, boolean twoFactorEnrolled, Instant verificationExpiresAt) {
        long activeReportCount = user.getRole() == UserRole.MANAGER
                ? userRepository.countByManagerIdAndRoleAndAccountStatus(
                        user.getId(), UserRole.RECRUIT, AccountStatus.ACTIVE)
                : 0L;
        return new AdminUserResponse(
                user.getId(),
                user.getEmail(),
                user.getName(),
                user.getRole(),
                user.getAccountStatus(),
                user.getDepartment() != null ? user.getDepartment().getId() : null,
                user.getDepartment() != null ? user.getDepartment().getName() : null,
                user.getManager() != null ? user.getManager().getId() : null,
                user.getManager() != null ? user.getManager().getName() : null,
                user.getStartDate(),
                activeReportCount,
                user.getVersion() != null ? user.getVersion() : 0L,
                user.getCreatedAt(),
                twoFactorEnrolled,
                verificationExpiresAt
        );
    }
}
