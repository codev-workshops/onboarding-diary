package com.codev.diary.tasks;

import com.codev.diary.common.InvalidRequestException;
import com.codev.diary.common.PageResponse;
import com.codev.diary.common.ResourceNotFoundException;
import com.codev.diary.security.AccessScope;
import com.codev.diary.security.AccessScopeService;
import com.codev.diary.security.AuthenticatedUser;
import com.codev.diary.security.Role;
import com.codev.diary.users.User;
import com.codev.diary.users.UserRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Business rules, access scoping (G15, G17) and lifecycle transitions (G5) for onboarding tasks. */
@Service
public class TaskService {

    private static final String RESOURCE = "Task";
    private static final Set<String> SORTABLE_FIELDS =
            Set.of("id", "title", "category", "status", "dueDate", "completedAt", "createdAt", "updatedAt");

    private final TaskRepository taskRepository;
    private final UserRepository userRepository;
    private final AccessScopeService accessScopeService;

    public TaskService(
            TaskRepository taskRepository, UserRepository userRepository, AccessScopeService accessScopeService) {
        this.taskRepository = taskRepository;
        this.userRepository = userRepository;
        this.accessScopeService = accessScopeService;
    }

    @Transactional(readOnly = true)
    public PageResponse<TaskDto> list(
            AuthenticatedUser caller,
            Long recruitId,
            TaskStatus status,
            TaskCategory category,
            LocalDate dueBefore,
            Boolean overdue,
            Pageable pageable) {
        validateSort(pageable.getSort());
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        AccessScope scope = accessScopeService.scopeFor(caller);
        Page<Task> page = taskRepository.findAll(
                TaskSpecifications.matching(scope, recruitId, status, category, dueBefore, overdue, today), pageable);
        Map<Long, String> recruitNames = loadRecruitNames(page);
        return PageResponse.from(page, task -> TaskDto.from(task, recruitNames.getOrDefault(task.getRecruitId(), ""), today));
    }

    @Transactional
    public TaskDto create(AuthenticatedUser caller, CreateTaskRequest request) {
        User recruit = resolveTargetRecruit(caller, request.recruitId());
        Task task = new Task(
                recruit.getId(),
                caller.id(),
                request.title().trim(),
                request.description(),
                request.category(),
                request.dueDate());
        Task saved = taskRepository.saveAndFlush(task);
        return TaskDto.from(saved, recruit.getFullName(), LocalDate.now(ZoneOffset.UTC));
    }

    @Transactional(readOnly = true)
    public TaskDto get(AuthenticatedUser caller, Long id) {
        Task task = findInScope(caller, id);
        return toDto(task, LocalDate.now(ZoneOffset.UTC));
    }

    @Transactional
    public TaskDto update(AuthenticatedUser caller, Long id, UpdateTaskRequest request) {
        Task task = findInScope(caller, id);
        requireEditPermission(caller, task);
        task.setTitle(request.title().trim());
        task.setDescription(request.description());
        task.setCategory(request.category());
        task.setDueDate(request.dueDate());
        Task saved = taskRepository.saveAndFlush(task);
        return toDto(saved, LocalDate.now(ZoneOffset.UTC));
    }

    @Transactional
    public TaskDto updateStatus(AuthenticatedUser caller, Long id, UpdateTaskStatusRequest request) {
        Task task = taskRepository.findByIdForUpdate(id).orElseThrow(() -> ResourceNotFoundException.of(RESOURCE, id));
        accessScopeService.requireInScope(caller, task, Task::getRecruitId, RESOURCE, id);
        task.transitionTo(request.status(), Instant.now());
        Task saved = taskRepository.saveAndFlush(task);
        return toDto(saved, LocalDate.now(ZoneOffset.UTC));
    }

    @Transactional
    public void delete(AuthenticatedUser caller, Long id) {
        Task task = findInScope(caller, id);
        requireEditPermission(caller, task);
        taskRepository.delete(task);
    }

    private User resolveTargetRecruit(AuthenticatedUser caller, Long requestedRecruitId) {
        Long targetId;
        if (caller.isRecruit()) {
            if (requestedRecruitId != null && !requestedRecruitId.equals(caller.id())) {
                throw ResourceNotFoundException.of("User", requestedRecruitId);
            }
            targetId = caller.id();
        } else {
            if (requestedRecruitId == null) {
                throw InvalidRequestException.forField("recruitId", "recruitId is required.");
            }
            accessScopeService.requireUserAccess(caller, requestedRecruitId, "User", requestedRecruitId);
            targetId = requestedRecruitId;
        }
        User recruit = userRepository
                .findById(targetId)
                .orElseThrow(() -> ResourceNotFoundException.of("User", targetId));
        if (recruit.getRole() != Role.RECRUIT) {
            throw InvalidRequestException.forField("recruitId", "Tasks can only be assigned to a recruit.");
        }
        return recruit;
    }

    private Task findInScope(AuthenticatedUser caller, Long id) {
        Task task = taskRepository.findById(id).orElseThrow(() -> ResourceNotFoundException.of(RESOURCE, id));
        return accessScopeService.requireInScope(caller, task, Task::getRecruitId, RESOURCE, id);
    }

    private void requireEditPermission(AuthenticatedUser caller, Task task) {
        if (caller.isRecruit() && !task.getCreatedBy().equals(caller.id())) {
            throw new AccessDeniedException("Recruits may only modify tasks they created.");
        }
    }

    private TaskDto toDto(Task task, LocalDate today) {
        String recruitName = userRepository
                .findById(task.getRecruitId())
                .map(User::getFullName)
                .orElse("");
        return TaskDto.from(task, recruitName, today);
    }

    private Map<Long, String> loadRecruitNames(Page<Task> page) {
        Set<Long> recruitIds = page.getContent().stream().map(Task::getRecruitId).collect(Collectors.toSet());
        if (recruitIds.isEmpty()) {
            return Map.of();
        }
        return userRepository.findAllById(recruitIds).stream()
                .collect(Collectors.toMap(User::getId, User::getFullName));
    }

    private void validateSort(Sort sort) {
        for (Sort.Order order : sort) {
            if (!SORTABLE_FIELDS.contains(order.getProperty())) {
                throw InvalidRequestException.forField("sort", "Unsupported sort field: " + order.getProperty());
            }
        }
    }
}
