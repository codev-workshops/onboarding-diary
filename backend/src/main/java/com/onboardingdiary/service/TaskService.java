package com.onboardingdiary.service;

import com.onboardingdiary.domain.AccountStatus;
import com.onboardingdiary.domain.Department;
import com.onboardingdiary.domain.DiaryEntityType;
import com.onboardingdiary.domain.TagMatchMode;
import com.onboardingdiary.domain.Task;
import com.onboardingdiary.domain.TaskCategory;
import com.onboardingdiary.domain.TaskIssueLink;
import com.onboardingdiary.domain.TaskPriority;
import com.onboardingdiary.domain.TaskStatus;
import com.onboardingdiary.domain.User;
import com.onboardingdiary.domain.UserRole;
import com.onboardingdiary.dto.ChecklistRefDto;
import com.onboardingdiary.dto.CreateTaskRequest;
import com.onboardingdiary.dto.PageResponse;
import com.onboardingdiary.dto.PaginationUtils;
import com.onboardingdiary.dto.TaskBoardResponse;
import com.onboardingdiary.dto.TaskResponse;
import com.onboardingdiary.dto.UpdateTaskRequest;
import com.onboardingdiary.exception.BadRequestException;
import com.onboardingdiary.exception.ConflictException;
import com.onboardingdiary.exception.ForbiddenException;
import com.onboardingdiary.exception.NotFoundException;
import com.onboardingdiary.export.TaskCsvExporter;
import com.onboardingdiary.repository.ChecklistRunRepository;
import com.onboardingdiary.repository.TaskCategoryRepository;
import com.onboardingdiary.repository.CommentRepository;
import com.onboardingdiary.repository.TaskIssueLinkRepository;
import com.onboardingdiary.repository.TaskRepository;
import com.onboardingdiary.repository.TimeEntryRepository;
import com.onboardingdiary.config.BusinessTime;
import com.onboardingdiary.repository.UserRepository;
import com.onboardingdiary.security.AuthenticatedUser;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class TaskService {

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "entryDate", "createdAt", "updatedAt", "title", "status", "priority"
    );

    public static final int MAX_BOARD_COLUMN_SIZE = 200;

    private static final Sort DEFAULT_SORT = Sort.by(
            Sort.Order.desc("entryDate"),
            Sort.Order.desc("createdAt")
    );

    private final TaskRepository taskRepository;
    private final TaskCategoryRepository taskCategoryRepository;
    private final UserRepository userRepository;
    private final TaskCsvExporter taskCsvExporter;
    private final EntityManager entityManager;
    private final TaskPermissionPolicy permissionPolicy;
    private final TaskBlockingService blockingService;
    private final TaskIssueLinkRepository linkRepository;
    private final CommentRepository commentRepository;
    private final DiaryChildCleaner childCleaner;
    private final AuditRecorder auditRecorder;
    private final TimeEntryRepository timeEntryRepository;
    private final ChecklistRunRepository checklistRunRepository;
    private final BusinessTime businessTime;

    @Transactional(readOnly = true)
    public List<ChecklistRefDto> listChecklistsInScope(AuthenticatedUser currentUser) {
        List<Object[]> rows = switch (currentUser.role()) {
            case RECRUIT -> checklistRunRepository.findDistinctChecklistsForRecruit(currentUser.id());
            case MANAGER -> checklistRunRepository.findDistinctChecklistsForManager(currentUser.id());
            case ADMIN -> checklistRunRepository.findAllDistinctRunChecklists();
            case PENDING, EMAIL_VERIFICATION -> List.of();
        };
        return rows.stream()
                .map(r -> new ChecklistRefDto((UUID) r[0], (String) r[1]))
                .toList();
    }

    @Transactional(readOnly = true)
    public PageResponse<TaskResponse> listTasks(
            AuthenticatedUser currentUser,
            List<TaskStatus> statuses,
            List<TaskPriority> priorities,
            UUID categoryId,
            LocalDate from,
            LocalDate to,
            UUID assigneeId,
            UUID departmentId,
            String query,
            Boolean overdue,
            List<String> tags,
            TagMatchMode tagMatch,
            UUID checklistId,
            Pageable pageable
    ) {
        validateDateRange(from, to);
        Pageable sanitized = PaginationUtils.sanitize(pageable, ALLOWED_SORT_FIELDS, DEFAULT_SORT);
        Specification<Task> spec = buildSpec(
                currentUser, statuses, priorities, categoryId, from, to, assigneeId, departmentId, query, overdue, tags, tagMatch, checklistId
        );
        Page<Task> page = taskRepository.findAll(spec, sanitized);
        Map<UUID, Long> minutes = totalMinutes(page.getContent());
        return PageResponse.from(page.map(task -> toResponse(task, null, minutes)));
    }

    @Transactional(readOnly = true)
    public List<TaskResponse> listAllTasks(
            AuthenticatedUser currentUser,
            List<TaskStatus> statuses,
            List<TaskPriority> priorities,
            UUID categoryId,
            LocalDate from,
            LocalDate to,
            UUID assigneeId,
            UUID departmentId,
            String query,
            Boolean overdue,
            List<String> tags,
            TagMatchMode tagMatch,
            UUID checklistId
    ) {
        validateDateRange(from, to);
        Specification<Task> spec = buildSpec(
                currentUser, statuses, priorities, categoryId, from, to, assigneeId, departmentId, query, overdue, tags, tagMatch, checklistId
        );
        List<Task> tasks = taskRepository.findAll(spec, DEFAULT_SORT);
        Map<UUID, Long> minutes = totalMinutes(tasks);
        return tasks.stream()
                .map(task -> toResponse(task, null, minutes))
                .toList();
    }

    /**
     * Task Board (US-64): the Task Log filters grouped by status. Recruits also get their private Drafts column.
     * Cards are ordered by priority (High first), then due date (earliest first, none last).
     */
    @Transactional(readOnly = true)
    public TaskBoardResponse board(
            AuthenticatedUser currentUser,
            List<TaskStatus> statuses,
            List<TaskPriority> priorities,
            UUID categoryId,
            LocalDate from,
            LocalDate to,
            UUID assigneeId,
            UUID departmentId,
            String query,
            Boolean overdue,
            List<String> tags,
            TagMatchMode tagMatch,
            UUID checklistId,
            int limit,
            int page
    ) {
        validateDateRange(from, to);
        Specification<Task> filters = buildSpec(
                currentUser, null, priorities, categoryId, from, to, assigneeId, departmentId, query, overdue, tags, tagMatch, checklistId
        );
        Pageable columnPage = PageRequest.of(Math.max(0, page), Math.max(1, Math.min(limit, MAX_BOARD_COLUMN_SIZE)));
        List<TaskBoardResponse.Column> columns = new ArrayList<>();
        for (TaskStatus status : TaskStatus.values()) {
            if ((status == TaskStatus.DRAFT && currentUser.role() != UserRole.RECRUIT)
                    || (statuses != null && !statuses.isEmpty() && !statuses.contains(status))) {
                continue;
            }
            Specification<Task> spec = filters
                    .and((root, cq, cb) -> cb.equal(root.get("status"), status))
                    .and(BOARD_ORDER);
            Page<Task> result = taskRepository.findAll(spec, columnPage);
            Map<UUID, Long> minutes = totalMinutes(result.getContent());
            columns.add(new TaskBoardResponse.Column(status, result.getTotalElements(),
                    result.getContent().stream().map(task -> toResponse(task, null, minutes)).toList()));
        }
        return new TaskBoardResponse(columns);
    }

    // Applied as a specification so the CASE expressions survive; Spring Data drops it from the count query.
    private static final Specification<Task> BOARD_ORDER = (root, cq, cb) -> {
        if (!Long.class.equals(cq.getResultType())) {
            cq.orderBy(
                    cb.asc(cb.selectCase()
                            .when(cb.equal(root.get("priority"), TaskPriority.HIGH), 0)
                            .when(cb.equal(root.get("priority"), TaskPriority.MEDIUM), 1)
                            .otherwise(2)),
                    cb.asc(cb.selectCase().when(cb.isNull(root.get("dueDate")), 1).otherwise(0)),
                    cb.asc(root.get("dueDate")),
                    cb.desc(root.get("createdAt")),
                    cb.asc(root.get("id"))
            );
        }
        return null;
    };

    @Transactional(readOnly = true)
    public byte[] exportTasksCsv(
            AuthenticatedUser currentUser,
            List<TaskStatus> statuses,
            List<TaskPriority> priorities,
            UUID categoryId,
            LocalDate from,
            LocalDate to,
            UUID assigneeId,
            UUID departmentId,
            String query,
            Boolean overdue,
            List<String> tags,
            TagMatchMode tagMatch,
            UUID checklistId
    ) {
        List<TaskResponse> rows = listAllTasks(currentUser, statuses, priorities, categoryId, from, to, assigneeId, departmentId, query,
                overdue, tags, tagMatch, checklistId);
        boolean includeRecruitColumn = currentUser.role() != UserRole.RECRUIT;
        return taskCsvExporter.export(rows, includeRecruitColumn);
    }

    @Transactional(readOnly = true)
    public TaskResponse getTask(AuthenticatedUser currentUser, UUID taskId) {
        Task task = taskRepository.findWithRelationsById(taskId)
                .orElseThrow(() -> new NotFoundException("TASK_NOT_FOUND", "Task not found."));
        if (!permissionPolicy.canView(currentUser, task)) {
            throw new NotFoundException("TASK_NOT_FOUND", "Task not found.");
        }
        return toDetailResponse(task);
    }

    @Transactional(rollbackFor = Exception.class)
    public TaskResponse createTask(AuthenticatedUser currentUser, CreateTaskRequest request) {
        if (currentUser.role() == UserRole.MANAGER) {
            return createManagerTask(currentUser, request);
        }
        if (currentUser.role() != UserRole.RECRUIT) {
            throw new ForbiddenException("TASK_CREATE_NOT_ALLOWED", "Only recruits and managers can create onboarding tasks.");
        }
        if (request.assigneeId() != null && !request.assigneeId().equals(currentUser.id())) {
            throw new BadRequestException("INVALID_ASSIGNEE", "Recruits can only create tasks for themselves.");
        }
        TaskStatus initialStatus = request.initialStatus() == null ? TaskStatus.DRAFT : request.initialStatus();
        if (initialStatus != TaskStatus.DRAFT && initialStatus != TaskStatus.TODO) {
            throw new BadRequestException(
                    "INVALID_INITIAL_STATUS",
                    "New tasks must start in Draft or To Do status."
            );
        }

        User recruit = userRepository.findWithRelationsById(currentUser.id())
                .orElseThrow(() -> new NotFoundException("USER_NOT_FOUND", "User account not found."));
        return toDetailResponse(saveNewTask(recruit, recruit, request, initialStatus));
    }

    /** US-58: published To Do task for one of the Manager's own active recruits. */
    private TaskResponse createManagerTask(AuthenticatedUser currentUser, CreateTaskRequest request) {
        if (request.initialStatus() != null && request.initialStatus() != TaskStatus.TODO) {
            throw new BadRequestException("INVALID_INITIAL_STATUS", "Manager-assigned tasks start in To Do status.");
        }
        if (request.assigneeId() == null) {
            throw new BadRequestException("ASSIGNEE_REQUIRED", "Choose the recruit this task is assigned to.");
        }
        User manager = userRepository.findById(currentUser.id())
                .orElseThrow(() -> new NotFoundException("USER_NOT_FOUND", "User account not found."));
        User assignee = userRepository.findWithRelationsById(request.assigneeId())
                .orElseThrow(() -> new BadRequestException("INVALID_ASSIGNEE", "Assignee must be one of your recruits."));
        // Same lock order as manager handover (manager, then recruit) so the stamp cannot go stale.
        entityManager.lock(manager, LockModeType.PESSIMISTIC_READ);
        entityManager.refresh(assignee, LockModeType.PESSIMISTIC_WRITE);
        if (assignee.getRole() != UserRole.RECRUIT
                || assignee.getAccountStatus() != AccountStatus.ACTIVE
                || assignee.getManager() == null
                || !assignee.getManager().getId().equals(manager.getId())) {
            throw new BadRequestException("INVALID_ASSIGNEE", "Assignee must be one of your active recruits.");
        }
        return toDetailResponse(saveNewTask(manager, assignee, request, TaskStatus.TODO));
    }

    private Task saveNewTask(User creator, User assignee, CreateTaskRequest request, TaskStatus initialStatus) {
        TaskCategory category = selectableCategory(request.categoryId(), assignee);

        Task task = new Task();
        task.setCreator(creator);
        task.setAssignee(assignee);
        task.setEntryDate(request.entryDate());
        task.setTitle(request.title().trim());
        task.setDescription(request.description().trim());
        task.setCategory(category);
        task.setPriority(request.priority());
        task.setDueDate(request.dueDate());
        task.setEstimateHours(request.estimateHours());
        task.setTags(TagNormalizer.normalize(request.tags()));
        task.setStatus(initialStatus);
        if (initialStatus == TaskStatus.COMPLETED) {
            task.setCompletedAt(businessTime.now());
        }

        if (initialStatus.isPublished()) {
            task.setDepartment(assignee.getDepartment());
            task.setManager(assignee.getManager());
        }
        Task saved = taskRepository.saveAndFlush(task);
        auditRecorder.created(DiaryEntityType.TASK, saved.getId(), creator.getId(),
                !initialStatus.isPublished(), saved.getTitle());
        return saved;
    }

    // READ COMMITTED: the blocking recompute must see links and issues committed by concurrent requests.
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public TaskResponse updateTask(AuthenticatedUser currentUser, UUID taskId, UpdateTaskRequest request) {
        if (currentUser.role() != UserRole.RECRUIT && currentUser.role() != UserRole.MANAGER) {
            throw new ForbiddenException("TASK_UPDATE_NOT_ALLOWED", "Only recruits and managers can modify onboarding tasks.");
        }
        Task task = taskRepository.findWithRelationsById(taskId)
                .orElseThrow(() -> new NotFoundException("TASK_NOT_FOUND", "Task not found."));
        if (!permissionPolicy.canView(currentUser, task)) {
            throw new NotFoundException("TASK_NOT_FOUND", "Task not found.");
        }
        if (!permissionPolicy.canChangeStatus(currentUser, task) && !permissionPolicy.canEditDetails(currentUser, task)) {
            throw new ForbiddenException("TASK_UPDATE_NOT_ALLOWED", "You cannot modify this task.");
        }
        if (task.getStatus().isTerminal()) {
            throw new ConflictException(
                    "TERMINAL_STATE_IMMUTABLE",
                    "Completed tasks cannot be modified."
            );
        }
        if (request.version() == null || !request.version().equals(task.getVersion())) {
            throw new ConflictException(
                    "OPTIMISTIC_LOCK_CONFLICT",
                    "This task was modified by another session. Please reload and try again."
            );
        }

        if (changesDetails(task, request) && !permissionPolicy.canEditDetails(currentUser, task)) {
            throw new ForbiddenException("TASK_FIELD_NOT_EDITABLE", "Only the task creator can edit its details.");
        }
        boolean changesStatus = request.status() != null && request.status() != task.getStatus();
        Map<String, String> before = AuditRecorder.snapshot(task);
        if (changesStatus && !permissionPolicy.canChangeStatus(currentUser, task)) {
            throw new ForbiddenException("TASK_STATUS_NOT_EDITABLE", "Only the assigned recruit can change the task status.");
        }
        if (request.entryDate() != null) {
            task.setEntryDate(request.entryDate());
        }
        if (request.title() != null) {
            String trimmed = request.title().trim();
            if (trimmed.isEmpty()) {
                throw new BadRequestException("INVALID_TITLE", "Task title cannot be blank.");
            }
            task.setTitle(trimmed);
        }
        if (request.description() != null) {
            String trimmed = request.description().trim();
            if (trimmed.isEmpty()) {
                throw new BadRequestException("INVALID_DESCRIPTION", "Task description cannot be blank.");
            }
            task.setDescription(trimmed);
        }
        // Keeping a now-inactive category is allowed; only a change must pick a selectable one (US-56).
        if (request.categoryId() != null && !request.categoryId().equals(task.getCategory().getId())) {
            task.setCategory(selectableCategory(request.categoryId(), task.getAssignee()));
        }
        if (request.priority() != null) {
            task.setPriority(request.priority());
        }
        if (Boolean.TRUE.equals(request.clearDueDate())) {
            task.setDueDate(null);
        } else if (request.dueDate() != null) {
            task.setDueDate(request.dueDate());
        }
        if (Boolean.TRUE.equals(request.clearEstimate())) {
            task.setEstimateHours(null);
        } else if (request.estimateHours() != null) {
            task.setEstimateHours(request.estimateHours());
        }
        if (request.tags() != null) {
            task.setTags(TagNormalizer.normalize(request.tags()));
        }
        if (changesStatus) {
            TaskStatus currentStatus = task.getStatus();
            TaskStatus targetStatus = request.status();
            if (targetStatus == TaskStatus.BLOCKED) {
                throw new ConflictException(
                        "BLOCKED_REQUIRES_OPEN_ISSUE",
                        "A task is blocked by linking an open issue to it."
                );
            }
            if (!currentStatus.canTransitionTo(targetStatus)) {
                throw new ConflictException(
                        "INVALID_STATE_TRANSITION",
                        "Cannot transition task from " + formatStatus(currentStatus)
                                + " to " + formatStatus(targetStatus) + "."
                );
            }
            if (!currentStatus.isPublished() && targetStatus.isPublished()) {
                User assignee = userRepository.findWithRelationsById(task.getAssignee().getId())
                        .orElseThrow(() -> new NotFoundException("USER_NOT_FOUND", "User account not found."));
                task.setDepartment(assignee.getDepartment());
                task.setManager(assignee.getManager());
                // ADR-29: lock linked issues, then the task, then decide To Do vs Blocked.
                blockingService.lockLinkedIssues(task.getId());
                blockingService.lockTask(task.getId());
                targetStatus = blockingService.publishedStatus(task.getId());
            }
            task.setStatus(targetStatus);
            if (targetStatus == TaskStatus.COMPLETED) {
                task.setCompletedAt(businessTime.now());
            } else {
                task.setCompletedAt(null);
            }
        }

        Task saved = taskRepository.saveAndFlush(task);
        auditRecorder.changes(DiaryEntityType.TASK, saved.getId(), currentUser.id(), !saved.getStatus().isPublished(),
                before, AuditRecorder.snapshot(saved));
        return toDetailResponse(saved);
    }

    // READ COMMITTED: after the row lock, the link/comment checks must see rows committed by concurrent requests.
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public void deleteTask(AuthenticatedUser currentUser, UUID taskId) {
        if (currentUser.role() != UserRole.RECRUIT && currentUser.role() != UserRole.MANAGER) {
            throw new ForbiddenException("TASK_DELETE_NOT_ALLOWED", "Only recruits and managers can delete onboarding tasks.");
        }
        Task task = taskRepository.findWithRelationsById(taskId)
                .orElseThrow(() -> new NotFoundException("TASK_NOT_FOUND", "Task not found."));
        if (!permissionPolicy.canView(currentUser, task)) {
            throw new NotFoundException("TASK_NOT_FOUND", "Task not found.");
        }
        if (!permissionPolicy.canDelete(currentUser, task)) {
            throw new ForbiddenException("TASK_DELETE_NOT_ALLOWED", "You cannot delete this task.");
        }
        // Same row lock that commenting and linking take, so neither can commit between this check and the delete.
        entityManager.refresh(task, LockModeType.PESSIMISTIC_WRITE);
        if (!permissionPolicy.canView(currentUser, task) || !permissionPolicy.canDelete(currentUser, task)) {
            throw new ForbiddenException("TASK_DELETE_NOT_ALLOWED", "You cannot delete this task.");
        }
        if (TaskPermissionPolicy.isManagerAssigned(task)) {
            if (task.getStatus() != TaskStatus.TODO || linkRepository.existsByTaskId(taskId)
                    || commentRepository.existsForEntity(DiaryEntityType.TASK, taskId)
                    || timeEntryRepository.existsByTaskId(taskId)) {
                throw new ConflictException(
                        "DELETE_NOT_ALLOWED",
                        "Only untouched To Do tasks without links or comments can be deleted."
                );
            }
        } else if (task.getStatus() != TaskStatus.DRAFT) {
            throw new ConflictException(
                    "DELETE_NOT_ALLOWED",
                    "Only draft tasks can be deleted."
            );
        }
        // The links go with the task; each surviving issue's history records the unlink.
        for (TaskIssueLink link : linkRepository.findByTaskId(taskId)) {
            auditRecorder.record(DiaryEntityType.ISSUE, link.getIssue().getId(), currentUser.id(),
                    !task.getStatus().isPublished(), AuditRecorder.LINKED_TASK, task.getTitle(), null);
        }
        childCleaner.deleteChildren(DiaryEntityType.TASK, taskId);
        taskRepository.delete(task);
        taskRepository.flush();
    }

    private Specification<Task> buildSpec(
            AuthenticatedUser currentUser,
            List<TaskStatus> statuses,
            List<TaskPriority> priorities,
            UUID categoryId,
            LocalDate from,
            LocalDate to,
            UUID assigneeId,
            UUID departmentId,
            String query,
            Boolean overdue,
            List<String> tags,
            TagMatchMode tagMatch,
            UUID checklistId
    ) {
        List<String> normalizedTags = TagNormalizer.normalizeFilter(tags);
        return (root, cq, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (currentUser.role() == UserRole.RECRUIT) {
                predicates.add(cb.equal(root.get("assignee").get("id"), currentUser.id()));
                predicates.add(cb.or(
                        cb.notEqual(root.get("status"), TaskStatus.DRAFT),
                        cb.equal(root.get("creator").get("id"), currentUser.id())
                ));
            } else if (currentUser.role() == UserRole.MANAGER) {
                predicates.add(cb.notEqual(root.get("status"), TaskStatus.DRAFT));
                predicates.add(cb.equal(root.get("manager").get("id"), currentUser.id()));
            } else if (currentUser.role() == UserRole.ADMIN) {
                predicates.add(cb.notEqual(root.get("status"), TaskStatus.DRAFT));
            } else {
                predicates.add(cb.disjunction());
            }

            if (statuses != null && !statuses.isEmpty()) {
                predicates.add(root.get("status").in(statuses));
            }
            if (priorities != null && !priorities.isEmpty()) {
                predicates.add(root.get("priority").in(priorities));
            }
            if (categoryId != null) {
                predicates.add(cb.equal(root.get("category").get("id"), categoryId));
            }
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("entryDate"), from));
            }
            if (to != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("entryDate"), to));
            }
            if (currentUser.role() != UserRole.RECRUIT) {
                if (assigneeId != null) {
                    predicates.add(cb.equal(root.get("assignee").get("id"), assigneeId));
                }
                if (departmentId != null) {
                    predicates.add(cb.equal(root.get("department").get("id"), departmentId));
                }
            }
            if (Boolean.TRUE.equals(overdue)) {
                predicates.add(cb.lessThan(root.get("dueDate"), businessTime.today()));
                predicates.add(cb.notEqual(root.get("status"), TaskStatus.COMPLETED));
            }
            if (!normalizedTags.isEmpty()) {
                predicates.add(TagSpecifications.hasTags(root, cq, cb, normalizedTags, tagMatch));
            }
            if (checklistId != null) {
                predicates.add(cb.equal(root.get("checklistRun").get("checklist").get("id"), checklistId));
            }
            if (query != null && !query.isBlank()) {
                String escaped = query.trim().toLowerCase(Locale.ROOT)
                        .replace("\\", "\\\\")
                        .replace("%", "\\%")
                        .replace("_", "\\_");
                String pattern = "%" + escaped + "%";
                if (currentUser.role() != UserRole.RECRUIT) {
                    Join<Task, User> assigneeJoin = root.join("assignee", JoinType.LEFT);
                    predicates.add(cb.or(
                            cb.like(cb.lower(root.get("title")), pattern, '\\'),
                            cb.like(cb.lower(root.get("description")), pattern, '\\'),
                            cb.like(cb.lower(assigneeJoin.get("name")), pattern, '\\'),
                            cb.like(cb.lower(assigneeJoin.get("email")), pattern, '\\')
                    ));
                } else {
                    predicates.add(cb.or(
                            cb.like(cb.lower(root.get("title")), pattern, '\\'),
                            cb.like(cb.lower(root.get("description")), pattern, '\\')
                    ));
                }
            }

            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    private static boolean changesDetails(Task task, UpdateTaskRequest request) {
        return (request.entryDate() != null && !request.entryDate().equals(task.getEntryDate()))
                || (request.title() != null && !request.title().trim().equals(task.getTitle()))
                || (request.description() != null && !request.description().trim().equals(task.getDescription()))
                || (request.categoryId() != null && !request.categoryId().equals(task.getCategory().getId()))
                || (request.priority() != null && request.priority() != task.getPriority())
                || (Boolean.TRUE.equals(request.clearDueDate()) ? task.getDueDate() != null
                        : request.dueDate() != null && !request.dueDate().equals(task.getDueDate()))
                || (Boolean.TRUE.equals(request.clearEstimate()) ? task.getEstimateHours() != null
                        : request.estimateHours() != null && (task.getEstimateHours() == null
                                || request.estimateHours().compareTo(task.getEstimateHours()) != 0))
                || (request.tags() != null && !TagNormalizer.normalize(request.tags()).equals(task.getTags()));
    }

    private void validateDateRange(LocalDate from, LocalDate to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new BadRequestException(
                    "INVALID_DATE_RANGE",
                    "Start date cannot be after end date."
            );
        }
    }

    private TaskCategory selectableCategory(UUID categoryId, User recruit) {
        TaskCategory category = taskCategoryRepository.findById(categoryId)
                .orElseThrow(() -> new BadRequestException("INVALID_TASK_CATEGORY", "Selected task category does not exist."));
        // Shared lock + re-read so an Admin rescope/deactivation (which locks the row for update) cannot interleave.
        entityManager.refresh(category, LockModeType.PESSIMISTIC_READ);
        if (!category.isActive()) {
            throw new BadRequestException("CATEGORY_INACTIVE", "Selected task category is inactive.");
        }
        Department scope = category.getDepartment();
        if (scope != null) {
            Department recruitDepartment = recruit.getDepartment();
            if (recruitDepartment == null || !scope.getId().equals(recruitDepartment.getId()) || !scope.isActive()) {
                throw new BadRequestException("CATEGORY_NOT_AVAILABLE",
                        "Selected task category is not available for your department.");
            }
        }
        return category;
    }

    private String formatStatus(TaskStatus status) {
        return switch (status) {
            case DRAFT -> "Draft";
            case TODO -> "To Do";
            case IN_PROGRESS -> "In Progress";
            case BLOCKED -> "Blocked";
            case COMPLETED -> "Completed";
        };
    }

    private TaskResponse toDetailResponse(Task task) {
        return toResponse(task, commentRepository.existsForEntity(DiaryEntityType.TASK, task.getId()),
                totalMinutes(List.of(task)));
    }

    private Map<UUID, Long> totalMinutes(List<Task> tasks) {
        Map<UUID, Long> totals = new HashMap<>();
        if (tasks.isEmpty()) {
            return totals;
        }
        for (Object[] row : timeEntryRepository.sumMinutesByTask(tasks.stream().map(Task::getId).toList())) {
            totals.put((UUID) row[0], ((Number) row[1]).longValue());
        }
        return totals;
    }

    private TaskResponse toResponse(Task task, Boolean everCommented, Map<UUID, Long> minutes) {
        return new TaskResponse(
                task.getId(),
                task.getCreator().getId(),
                task.getCreator().getName(),
                task.getAssignee().getId(),
                task.getAssignee().getName(),
                task.getAssignee().getEmail(),
                task.getEntryDate(),
                task.getTitle(),
                task.getDescription(),
                task.getCategory().getId(),
                task.getCategory().getName(),
                task.getPriority(),
                task.getStatus(),
                task.getDepartment() != null ? task.getDepartment().getId() : null,
                task.getDepartment() != null ? task.getDepartment().getName() : null,
                task.getManager() != null ? task.getManager().getId() : null,
                task.getManager() != null ? task.getManager().getName() : null,
                task.getVersion(),
                task.getCreatedAt(),
                task.getUpdatedAt(),
                everCommented,
                task.getDueDate(),
                task.getEstimateHours(),
                minutes.getOrDefault(task.getId(), 0L),
                task.getDueDate() != null && task.getStatus() != TaskStatus.COMPLETED
                        && task.getDueDate().isBefore(businessTime.today()),
                task.getTags() != null ? task.getTags().stream().sorted().toList() : List.of(),
                task.getChecklistRun() != null && task.getChecklistRun().getChecklist() != null
                        ? new ChecklistRefDto(
                                task.getChecklistRun().getChecklist().getId(),
                                task.getChecklistRun().getChecklist().getName())
                        : null
        );
    }
}
