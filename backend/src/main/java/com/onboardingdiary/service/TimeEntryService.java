package com.onboardingdiary.service;

import com.onboardingdiary.domain.DiaryEntityType;
import com.onboardingdiary.domain.Task;
import com.onboardingdiary.domain.TimeEntry;
import com.onboardingdiary.dto.TimeEntryRequest;
import com.onboardingdiary.dto.TimeEntryResponse;
import com.onboardingdiary.exception.BadRequestException;
import com.onboardingdiary.exception.ConflictException;
import com.onboardingdiary.exception.ForbiddenException;
import com.onboardingdiary.exception.NotFoundException;
import com.onboardingdiary.repository.TaskRepository;
import com.onboardingdiary.repository.TimeEntryRepository;
import com.onboardingdiary.repository.UserRepository;
import com.onboardingdiary.security.AuthenticatedUser;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Time the assignee logs against a task (US-63). Task access is checked first, so a task the caller cannot see is
 * reported as not found; entries are frozen once the task is completed.
 */
@Service
@RequiredArgsConstructor
public class TimeEntryService {

    private final TimeEntryRepository timeEntryRepository;
    private final TaskRepository taskRepository;
    private final UserRepository userRepository;
    private final DiaryRecordResolver records;
    private final AuditRecorder auditRecorder;

    @Transactional(readOnly = true)
    public List<TimeEntryResponse> list(AuthenticatedUser user, UUID taskId) {
        DiaryRecordResolver.Parent parent = records.resolve(user, DiaryEntityType.TASK, taskId, false);
        return timeEntryRepository.findByTask(taskId).stream()
                .map(entry -> toResponse(user, parent, entry))
                .toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public TimeEntryResponse add(AuthenticatedUser user, UUID taskId, TimeEntryRequest request) {
        DiaryRecordResolver.Parent parent = records.resolve(user, DiaryEntityType.TASK, taskId, true);
        Task task = taskRepository.findWithRelationsById(taskId).orElseThrow(TimeEntryService::taskNotFound);
        if (!task.getAssignee().getId().equals(user.id())) {
            throw new ForbiddenException("TIME_ENTRY_NOT_ALLOWED", "Only the task assignee can log time.");
        }
        requireOpen(parent);
        TimeEntry entry = new TimeEntry();
        entry.setTask(task);
        entry.setAuthor(userRepository.getReferenceById(user.id()));
        apply(entry, request);
        TimeEntry saved = timeEntryRepository.saveAndFlush(entry);
        record(user, parent, null, describe(saved));
        return toResponse(user, parent, saved);
    }

    // READ COMMITTED: the entry is read before its task is locked.
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public TimeEntryResponse update(AuthenticatedUser user, UUID entryId, TimeEntryRequest request) {
        TimeEntry entry = timeEntryRepository.findWithRelationsById(entryId).orElseThrow(TimeEntryService::notFound);
        DiaryRecordResolver.Parent parent = requireModifiable(user, entry, request.version());
        String previous = describe(entry);
        apply(entry, request);
        TimeEntry saved = timeEntryRepository.saveAndFlush(entry);
        String current = describe(saved);
        if (!current.equals(previous)) {
            record(user, parent, previous, current);
        }
        return toResponse(user, parent, saved);
    }

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public void delete(AuthenticatedUser user, UUID entryId, Long version) {
        TimeEntry entry = timeEntryRepository.findWithRelationsById(entryId).orElseThrow(TimeEntryService::notFound);
        DiaryRecordResolver.Parent parent = requireModifiable(user, entry, version);
        record(user, parent, describe(entry), null);
        timeEntryRepository.delete(entry);
        timeEntryRepository.flush();
    }

    /** Total logged minutes for each of the given tasks; tasks without entries are absent. */
    @Transactional(readOnly = true)
    public Map<UUID, Long> totalMinutes(Collection<UUID> taskIds) {
        Map<UUID, Long> totals = new HashMap<>();
        if (taskIds.isEmpty()) {
            return totals;
        }
        for (Object[] row : timeEntryRepository.sumMinutesByTask(taskIds)) {
            totals.put((UUID) row[0], ((Number) row[1]).longValue());
        }
        return totals;
    }

    private DiaryRecordResolver.Parent requireModifiable(AuthenticatedUser user, TimeEntry entry, Long version) {
        DiaryRecordResolver.Parent parent = records.resolve(user, DiaryEntityType.TASK, entry.getTask().getId(), true);
        if (!entry.getAuthor().getId().equals(user.id())) {
            throw new ForbiddenException("TIME_ENTRY_NOT_ALLOWED", "Only the author can change a time entry.");
        }
        requireOpen(parent);
        if (version == null || !version.equals(entry.getVersion())) {
            throw new ConflictException(
                    "OPTIMISTIC_LOCK_CONFLICT",
                    "This time entry was modified by another session. Please reload and try again."
            );
        }
        return parent;
    }

    private static void requireOpen(DiaryRecordResolver.Parent parent) {
        if (parent.closed()) {
            throw new BadRequestException("RECORD_CLOSED", "Time entries of a completed task cannot be changed.");
        }
    }

    private static void apply(TimeEntry entry, TimeEntryRequest request) {
        entry.setEntryDate(request.entryDate());
        entry.setMinutes(request.minutes());
        String note = request.note() == null ? null : request.note().trim();
        entry.setNote(note == null || note.isEmpty() ? null : note);
    }

    private void record(AuthenticatedUser user, DiaryRecordResolver.Parent parent, String oldValue, String newValue) {
        auditRecorder.record(DiaryEntityType.TASK, parent.id(), user.id(), !parent.published(),
                AuditRecorder.TIME_ENTRY, oldValue, newValue);
    }

    /** History text of an entry, e.g. {@code 2026-12-03 · 1h 30m · Pairing on the build}. */
    static String describe(TimeEntry entry) {
        String text = entry.getEntryDate() + " · " + duration(entry.getMinutes());
        return entry.getNote() == null ? text : text + " · " + entry.getNote();
    }

    static String duration(long minutes) {
        long hours = minutes / 60;
        long rest = minutes % 60;
        if (hours == 0) {
            return rest + "m";
        }
        return rest == 0 ? hours + "h" : hours + "h " + rest + "m";
    }

    private static TimeEntryResponse toResponse(AuthenticatedUser user, DiaryRecordResolver.Parent parent, TimeEntry entry) {
        return new TimeEntryResponse(
                entry.getId(),
                entry.getAuthor().getId(),
                entry.getAuthor().getName(),
                entry.getEntryDate(),
                entry.getMinutes(),
                entry.getNote(),
                entry.getAuthor().getId().equals(user.id()) && !parent.closed(),
                entry.getVersion(),
                entry.getCreatedAt()
        );
    }

    private static NotFoundException notFound() {
        return new NotFoundException("TIME_ENTRY_NOT_FOUND", "Time entry not found.");
    }

    private static NotFoundException taskNotFound() {
        return new NotFoundException("TASK_NOT_FOUND", "Task not found.");
    }
}
