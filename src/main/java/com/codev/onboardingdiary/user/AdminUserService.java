package com.codev.onboardingdiary.user;

import com.codev.onboardingdiary.common.ApiException;
import com.codev.onboardingdiary.common.FieldErrors;
import com.codev.onboardingdiary.common.PageResponse;
import com.codev.onboardingdiary.common.Paging;
import com.codev.onboardingdiary.feedback.FeedbackNoteRepository;
import com.codev.onboardingdiary.issue.IssueRepository;
import com.codev.onboardingdiary.note.GeneralNoteRepository;
import com.codev.onboardingdiary.observability.AuditLog;
import com.codev.onboardingdiary.security.AppUserDetails;
import com.codev.onboardingdiary.task.TaskRepository;
import com.codev.onboardingdiary.user.dto.AdminUserCreateRequest;
import com.codev.onboardingdiary.user.dto.AdminUserUpdateRequest;
import com.codev.onboardingdiary.user.dto.ManagerOption;
import com.codev.onboardingdiary.user.dto.UserResponse;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminUserService {

    private static final Map<String, String> SORTS = Map.of("fullName", "fullName", "username", "username",
            "email", "email", "role", "role", "createdAt", "createdAt", "enabled", "enabled");

    private final UserRepository users;
    private final UserService userService;
    private final PasswordEncoder encoder;
    private final TaskRepository tasks;
    private final IssueRepository issues;
    private final FeedbackNoteRepository feedback;
    private final GeneralNoteRepository notes;
    private final AuditLog audit;

    public AdminUserService(UserRepository users, UserService userService, PasswordEncoder encoder,
                            TaskRepository tasks, IssueRepository issues, FeedbackNoteRepository feedback,
                            GeneralNoteRepository notes, AuditLog audit) {
        this.users = users;
        this.userService = userService;
        this.encoder = encoder;
        this.tasks = tasks;
        this.issues = issues;
        this.feedback = feedback;
        this.notes = notes;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public PageResponse<UserResponse> list(Role role, Boolean enabled, Boolean unassigned, String q, Integer page,
                                           Integer size, String sort) {
        if (q != null && q.length() > 100) {
            throw ApiException.invalidField("q", "must be at most 100 characters");
        }
        Pageable pageable = Paging.of(page, size, sort, SORTS, Sort.by("fullName").and(Sort.by("id")));
        Specification<User> spec = (root, query, cb) -> cb.conjunction();
        if (role != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("role"), role));
        }
        if (enabled != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("enabled"), enabled));
        }
        if (Boolean.TRUE.equals(unassigned)) {
            spec = spec.and((root, query, cb) -> cb.and(cb.equal(root.get("role"), Role.NEW_RECRUIT),
                    cb.isNull(root.get("manager"))));
        }
        if (q != null && !q.isBlank()) {
            String pattern = "%" + q.trim().toLowerCase(Locale.ROOT).replace("%", "\\%").replace("_", "\\_") + "%";
            spec = spec.and((root, query, cb) -> cb.or(
                    cb.like(cb.lower(root.get("fullName")), pattern, '\\'),
                    cb.like(root.get("username"), pattern, '\\'),
                    cb.like(root.get("email"), pattern, '\\')));
        }
        return PageResponse.of(users.findAll(spec, pageable), UserResponse::of);
    }

    @Transactional(readOnly = true)
    public UserResponse get(Long id) {
        return UserResponse.of(find(id));
    }

    @Transactional
    public UserResponse create(AdminUserCreateRequest req, AppUserDetails admin) {
        String username = req.username().toLowerCase(Locale.ROOT);
        String email = req.email().toLowerCase(Locale.ROOT);
        FieldErrors errors = new FieldErrors();
        PasswordPolicy.check(errors, "password", req.password(), username);
        userService.checkStartDate(errors, req.startDate());
        errors.throwIfAny();
        User manager = resolveManager(req.role(), req.managerId());
        userService.checkUnique(username, email, null);
        User user = new User(username, email, encoder.encode(req.password()), req.fullName(), req.role());
        user.setManager(manager);
        user.setStartDate(req.startDate());
        user.setJobTitle(req.jobTitle());
        user.setDepartment(req.department());
        users.save(user);
        audit.info("admin.user.created", "actor", admin.getUsername(), "target", username, "role", req.role(),
                "manager", manager == null ? null : manager.getUsername());
        return UserResponse.of(user);
    }

    @Transactional
    public UserResponse update(Long id, AdminUserUpdateRequest req, AppUserDetails admin) {
        User user = find(id);
        user.checkVersion(req.version());
        String username = req.username().toLowerCase(Locale.ROOT);
        String email = req.email().toLowerCase(Locale.ROOT);
        FieldErrors errors = new FieldErrors();
        userService.checkStartDate(errors, req.startDate());
        errors.throwIfAny();
        if (id.equals(admin.getId()) && req.role() != user.getRole()) {
            throw ApiException.invalidField("role", "You cannot change your own role");
        }
        if (user.getRole() == Role.MANAGER && req.role() != Role.MANAGER && users.countByManager_Id(id) > 0) {
            throw ApiException.conflict("This manager still has assigned recruits. Reassign them first.");
        }
        User manager = resolveManager(req.role(), req.managerId());
        userService.checkUnique(username, email, id);
        Role oldRole = user.getRole();
        String oldManager = user.getManager() == null ? null : user.getManager().getUsername();
        String oldUsername = user.getUsername();
        user.setUsername(username);
        user.setEmail(email);
        user.setFullName(req.fullName());
        user.setRole(req.role());
        user.setManager(req.role() == Role.NEW_RECRUIT ? manager : null);
        user.setStartDate(req.startDate());
        user.setJobTitle(req.jobTitle());
        user.setDepartment(req.department());
        users.flush();
        audit.info("admin.user.updated", "actor", admin.getUsername(), "target", username, "previousUsername",
                oldUsername.equals(username) ? null : oldUsername);
        if (oldRole != req.role()) {
            audit.info("admin.user.role_changed", "actor", admin.getUsername(), "target", username, "from", oldRole,
                    "to", req.role());
        }
        String newManager = user.getManager() == null ? null : user.getManager().getUsername();
        if (!java.util.Objects.equals(oldManager, newManager)) {
            audit.info("manager.assignment.changed", "actor", admin.getUsername(), "recruit", username, "from",
                    oldManager, "to", newManager);
        }
        return UserResponse.of(user);
    }

    @Transactional
    public UserResponse assignManager(Long id, Long managerId, AppUserDetails admin) {
        User user = find(id);
        if (!user.isRecruit()) {
            throw ApiException.invalidField("managerId", "Only new recruits can be assigned to a manager");
        }
        User manager = resolveManager(Role.NEW_RECRUIT, managerId);
        String oldManager = user.getManager() == null ? null : user.getManager().getUsername();
        user.setManager(manager);
        audit.info("manager.assignment.changed", "actor", admin.getUsername(), "recruit", user.getUsername(), "from",
                oldManager, "to", manager == null ? null : manager.getUsername());
        return UserResponse.of(user);
    }

    @Transactional
    public UserResponse setEnabled(Long id, boolean enabled, AppUserDetails admin) {
        User user = find(id);
        if (!enabled && id.equals(admin.getId())) {
            throw ApiException.badRequest("You cannot disable your own account");
        }
        if (!enabled && user.getRole() == Role.MANAGER && users.countByManager_Id(id) > 0) {
            throw ApiException.conflict("This manager still has assigned recruits. Reassign them first.");
        }
        user.setEnabled(enabled);
        audit.warn(enabled ? "admin.user.enabled" : "admin.user.disabled", "actor", admin.getUsername(), "target",
                user.getUsername());
        return UserResponse.of(user);
    }

    @Transactional
    public void resetPassword(Long id, String newPassword, AppUserDetails admin) {
        User user = find(id);
        FieldErrors errors = new FieldErrors();
        PasswordPolicy.check(errors, "newPassword", newPassword, user.getUsername());
        errors.throwIfAny();
        user.setPasswordHash(encoder.encode(newPassword));
        audit.warn("admin.user.password_reset", "actor", admin.getUsername(), "target", user.getUsername());
    }

    @Transactional
    public void delete(Long id, AppUserDetails admin) {
        User user = find(id);
        if (id.equals(admin.getId())) {
            throw ApiException.badRequest("You cannot delete your own account");
        }
        long references = tasks.countByRecruitId(id) + issues.countByRecruitId(id) + notes.countByRecruitId(id)
                + feedback.countByRecruitId(id) + feedback.countByAuthorId(id) + users.countByManager_Id(id);
        if (references > 0) {
            throw ApiException.conflict("This user has diary entries, feedback or recruits. Disable the account instead.");
        }
        users.delete(user);
        audit.warn("admin.user.deleted", "actor", admin.getUsername(), "target", user.getUsername());
    }

    @Transactional(readOnly = true)
    public List<ManagerOption> managers() {
        Map<Long, Long> counts = recruitCounts();
        return users.findByRoleAndEnabledTrueOrderByFullNameAsc(Role.MANAGER).stream()
                .map(m -> new ManagerOption(m.getId(), m.getFullName(), counts.getOrDefault(m.getId(), 0L)))
                .toList();
    }

    public Map<Long, Long> recruitCounts() {
        Map<Long, Long> counts = new HashMap<>();
        for (Object[] row : users.countRecruitsPerManager()) {
            counts.put((Long) row[0], (Long) row[1]);
        }
        return counts;
    }

    private User resolveManager(Role role, Long managerId) {
        if (managerId == null) {
            return null;
        }
        if (role != Role.NEW_RECRUIT) {
            throw ApiException.invalidField("managerId", "Only new recruits can be assigned to a manager");
        }
        return users.findById(managerId)
                .filter(m -> m.getRole() == Role.MANAGER && m.isEnabled())
                .orElseThrow(() -> ApiException.invalidField("managerId", "must be an enabled manager"));
    }

    private User find(Long id) {
        return users.findById(id).orElseThrow(() -> ApiException.notFound("User not found"));
    }
}
