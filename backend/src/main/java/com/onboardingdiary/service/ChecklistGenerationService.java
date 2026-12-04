package com.onboardingdiary.service;

import com.onboardingdiary.config.BusinessTime;
import com.onboardingdiary.domain.AccountStatus;
import com.onboardingdiary.domain.Checklist;
import com.onboardingdiary.domain.ChecklistCreationMode;
import com.onboardingdiary.domain.ChecklistItem;
import com.onboardingdiary.domain.ChecklistRun;
import com.onboardingdiary.domain.DiaryEntityType;
import com.onboardingdiary.domain.Task;
import com.onboardingdiary.domain.TaskStatus;
import com.onboardingdiary.domain.User;
import com.onboardingdiary.domain.UserRole;
import com.onboardingdiary.dto.ChecklistDtos.ChecklistProgressDto;
import com.onboardingdiary.dto.ChecklistDtos.ManualRunRequest;
import com.onboardingdiary.dto.RecruitOptionResponse;
import com.onboardingdiary.exception.BadRequestException;
import com.onboardingdiary.exception.ConflictException;
import com.onboardingdiary.exception.ForbiddenException;
import com.onboardingdiary.exception.NotFoundException;
import com.onboardingdiary.repository.ChecklistRepository;
import com.onboardingdiary.repository.ChecklistRunRepository;
import com.onboardingdiary.repository.TaskRepository;
import com.onboardingdiary.repository.UserRepository;
import com.onboardingdiary.security.AuthenticatedUser;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Generates onboarding tasks from checklists (ADR-32 & ADR-33):
 * - Always acquires locks in the order: users (recruit) -> checklists by id.
 * - Flushes the ChecklistRun row BEFORE inserting tasks so the unique (checklist_id, recruit_id)
 *   constraint catches concurrent duplicates fast and maps to 409 CHECKLIST_ALREADY_RUN.
 * - AUTO runs participate in the caller's AdminUserService transaction so any failure rolls back
 *   the Admin assignment cleanly.
 */
@Service
@RequiredArgsConstructor
public class ChecklistGenerationService {

    private final ChecklistRepository checklistRepository;
    private final ChecklistRunRepository checklistRunRepository;
    private final TaskRepository taskRepository;
    private final UserRepository userRepository;
    private final ChecklistPermissionPolicy permissionPolicy;
    private final ChecklistProgressService checklistProgressService;
    private final AuditRecorder auditRecorder;
    private final BusinessTime businessTime;

    /**
     * Runs all enabled AUTO checklists for the recruit's department that have not yet run for them.
     * Caller MUST already hold a transaction (and row lock on the recruit) per ADR-32/33.
     */
    public void runAutoChecklists(User recruit) {
        if (recruit.getRole() != UserRole.RECRUIT
                || recruit.getAccountStatus() != AccountStatus.ACTIVE
                || recruit.getDepartment() == null
                || recruit.getManager() == null) {
            return;
        }
        List<Checklist> candidates = checklistRepository.findEnabledByDepartmentAndModeOrderById(
                recruit.getDepartment().getId(), ChecklistCreationMode.AUTO
        );
        if (candidates.isEmpty()) {
            return;
        }
        Set<UUID> alreadyRun = new HashSet<>(checklistRunRepository.findChecklistIdsByRecruitId(recruit.getId()));
        for (Checklist candidate : candidates) {
            if (alreadyRun.contains(candidate.getId())) {
                continue;
            }
            Checklist locked = checklistRepository.findByIdForUpdate(candidate.getId()).orElse(null);
            if (locked == null || !locked.isEnabled() || locked.getCreationMode() != ChecklistCreationMode.AUTO) {
                continue;
            }
            generateRun(locked, recruit, ChecklistCreationMode.AUTO, null);
        }
    }

    /** US-69: Manual generation for a recruit. Lock order: recruit row -> checklist row (ADR-33). */
    @Transactional(rollbackFor = Exception.class)
    public ChecklistProgressDto runManualChecklist(
            AuthenticatedUser currentUser,
            UUID checklistId,
            ManualRunRequest request
    ) {
        permissionPolicy.requireManagerOrAdminDepartmentScope(currentUser);

        // Step 1: Lock recruit row FIRST (ADR-33)
        userRepository.findByIdForUpdate(request.recruitId())
                .orElseThrow(() -> new BadRequestException("RECRUIT_NOT_IN_DEPARTMENT",
                        "Selected recruit does not exist."));
        User recruit = userRepository.findWithRelationsById(request.recruitId())
                .orElseThrow(() -> new BadRequestException("RECRUIT_NOT_IN_DEPARTMENT",
                        "Selected recruit does not exist."));

        // Step 2: Lock checklist row SECOND (ADR-33)
        Checklist checklist = checklistRepository.findByIdForUpdate(checklistId)
                .orElseThrow(() -> new NotFoundException("CHECKLIST_NOT_FOUND", "Checklist not found."));
        permissionPolicy.assertCanAccessChecklist(currentUser, checklist);

        if (request.version() != null && !request.version().equals(checklist.getVersion())) {
            throw new ConflictException("OPTIMISTIC_LOCK_CONFLICT",
                    "This checklist was updated elsewhere. Reload the latest version before generating.");
        }
        if (!checklist.isEnabled()) {
            throw new BadRequestException("CHECKLIST_DISABLED",
                    "Only enabled checklists can generate tasks.");
        }
        if (checklist.getCreationMode() != ChecklistCreationMode.MANUAL) {
            throw new BadRequestException("CHECKLIST_MODE_AUTO",
                    "This checklist is set to Automatic mode and cannot be generated manually.");
        }
        if (recruit.getRole() != UserRole.RECRUIT
                || recruit.getAccountStatus() != AccountStatus.ACTIVE
                || recruit.getDepartment() == null
                || !recruit.getDepartment().getId().equals(checklist.getDepartment().getId())) {
            throw new BadRequestException("RECRUIT_NOT_IN_DEPARTMENT",
                    "Selected user must be an active Recruit in the checklist's department.");
        }
        if (recruit.getManager() == null) {
            throw new BadRequestException("RECRUIT_NOT_IN_DEPARTMENT",
                    "Selected recruit must have an assigned Manager before generating checklist tasks.");
        }
        if (currentUser.role() == UserRole.MANAGER
                && !recruit.getManager().getId().equals(currentUser.id())) {
            throw new ForbiddenException("CHECKLIST_OUT_OF_SCOPE",
                    "Managers can only generate checklists for their own assigned recruits.");
        }

        User actor = userRepository.findById(currentUser.id())
                .orElseThrow(() -> new NotFoundException("USER_NOT_FOUND", "User account not found."));
        ChecklistRun run = generateRun(checklist, recruit, ChecklistCreationMode.MANUAL, actor);
        return checklistProgressService.computeProgressForRuns(List.of(run)).get(0);
    }

    @Transactional(readOnly = true)
    public List<RecruitOptionResponse> listEligibleRecruits(AuthenticatedUser currentUser, UUID checklistId) {
        permissionPolicy.requireManagerOrAdminDepartmentScope(currentUser);
        Checklist checklist = checklistRepository.findWithDetailsById(checklistId)
                .orElseThrow(() -> new NotFoundException("CHECKLIST_NOT_FOUND", "Checklist not found."));
        permissionPolicy.assertCanAccessChecklist(currentUser, checklist);

        List<User> candidates;
        if (currentUser.role() == UserRole.MANAGER) {
            candidates = userRepository.findByManagerIdAndRoleAndAccountStatus(
                    currentUser.id(), UserRole.RECRUIT, AccountStatus.ACTIVE
            );
        } else {
            candidates = userRepository.findByDepartmentIdAndRoleAndAccountStatus(
                    checklist.getDepartment().getId(), UserRole.RECRUIT, AccountStatus.ACTIVE
            );
        }
        Set<UUID> alreadyRunIds = checklistRunRepository.findByChecklistIdOrderByGeneratedAtDesc(checklistId)
                .stream()
                .map(r -> r.getRecruit().getId())
                .collect(Collectors.toSet());
        UUID deptId = checklist.getDepartment().getId();
        String deptName = checklist.getDepartment().getName();
        return candidates.stream()
                .filter(u -> u.getDepartment() != null && u.getDepartment().getId().equals(deptId))
                .filter(u -> u.getManager() != null)
                .filter(u -> !alreadyRunIds.contains(u.getId()))
                .sorted(Comparator.comparing(User::getName, String.CASE_INSENSITIVE_ORDER))
                .map(u -> new RecruitOptionResponse(u.getId(), u.getName(), u.getEmail(), deptId, deptName))
                .toList();
    }

    private ChecklistRun generateRun(
            Checklist checklist,
            User recruit,
            ChecklistCreationMode mode,
            User actor
    ) {
        List<ChecklistItem> items = checklist.getItems().stream()
                .sorted(Comparator.comparingInt(ChecklistItem::getSortOrder))
                .toList();
        if (items.isEmpty()) {
            throw new ConflictException("CHECKLIST_INVALID",
                    "Checklist '" + checklist.getName() + "' has no task rows. Fix or disable it before continuing.");
        }
        List<Integer> invalidRows = ChecklistService.findInvalidRows(items, checklist.getDepartment().getId());
        if (!invalidRows.isEmpty()) {
            throw new ConflictException("CHECKLIST_INVALID",
                    "Checklist '" + checklist.getName() + "' has invalid row(s) " + invalidRows
                            + ". Fix or disable it before continuing.");
        }

        Instant now = businessTime.now();
        LocalDate today = businessTime.today();

        ChecklistRun run = new ChecklistRun();
        run.setChecklist(checklist);
        run.setRecruit(recruit);
        run.setMode(mode);
        run.setGeneratedBy(actor);
        run.setGeneratedAt(now);

        try {
            run = checklistRunRepository.saveAndFlush(run);
        } catch (DataIntegrityViolationException e) {
            throw new ConflictException("CHECKLIST_ALREADY_RUN",
                    "Checklist '" + checklist.getName() + "' has already been run for this recruit.");
        }

        User creator = recruit.getManager();
        for (ChecklistItem item : items) {
            Task task = new Task();
            task.setCreator(creator);
            task.setAssignee(recruit);
            task.setDepartment(recruit.getDepartment());
            task.setManager(creator);
            task.setEntryDate(today);
            task.setTitle(item.getTitle());
            task.setDescription(item.getDescription() == null ? "" : item.getDescription());
            task.setCategory(item.getCategory());
            task.setPriority(item.getPriority());
            task.setDueDate(item.getDueInDays() == null ? null : today.plusDays(item.getDueInDays()));
            task.setEstimateHours(item.getEstimateHours());
            task.setStatus(TaskStatus.TODO);
            task.setChecklistRun(run);
            Task saved = taskRepository.saveAndFlush(task);
            auditRecorder.created(
                    DiaryEntityType.TASK,
                    saved.getId(),
                    creator.getId(),
                    false,
                    "Generated from checklist " + checklist.getName()
            );
        }
        return run;
    }
}
