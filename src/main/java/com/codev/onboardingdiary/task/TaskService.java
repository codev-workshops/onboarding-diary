package com.codev.onboardingdiary.task;

import static com.codev.onboardingdiary.entry.EntrySpecs.dateBetween;
import static com.codev.onboardingdiary.entry.EntrySpecs.eq;
import static com.codev.onboardingdiary.entry.EntrySpecs.recruit;
import static com.codev.onboardingdiary.entry.EntrySpecs.tag;
import static com.codev.onboardingdiary.entry.EntrySpecs.text;

import com.codev.onboardingdiary.common.ApiException;
import com.codev.onboardingdiary.common.DateRange;
import com.codev.onboardingdiary.common.FieldErrors;
import com.codev.onboardingdiary.common.PageResponse;
import com.codev.onboardingdiary.common.Paging;
import com.codev.onboardingdiary.common.TagUtils;
import com.codev.onboardingdiary.entry.EntryRules;
import com.codev.onboardingdiary.observability.AppMetrics;
import com.codev.onboardingdiary.security.AccessPolicy;
import com.codev.onboardingdiary.security.AppUserDetails;
import com.codev.onboardingdiary.user.User;
import java.time.LocalDate;
import java.util.Map;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TaskService {

    private static final Map<String, String> SORTS = Map.of("taskDate", "taskDate", "title", "title",
            "status", "status", "priority", "priority", "createdAt", "createdAt");
    private static final Sort DEFAULT_SORT = Sort.by(Sort.Order.desc("taskDate"), Sort.Order.desc("createdAt"),
            Sort.Order.desc("id"));

    private final TaskRepository tasks;
    private final AccessPolicy access;
    private final EntryRules rules;
    private final AppMetrics metrics;

    public TaskService(TaskRepository tasks, AccessPolicy access, EntryRules rules, AppMetrics metrics) {
        this.tasks = tasks;
        this.access = access;
        this.rules = rules;
        this.metrics = metrics;
    }

    @Transactional(readOnly = true)
    public PageResponse<TaskResponse> list(AppUserDetails caller, Long recruitId, LocalDate from, LocalDate to,
                                           TaskStatus status, TaskPriority priority, String tagFilter, String q,
                                           Integer page, Integer size, String sort) {
        DateRange.ofOptional(from, to);
        DateRange.checkQuery(q);
        User owner = access.resolveListRecruit(caller, recruitId);
        Specification<Task> spec = Specification.<Task>where(recruit(owner.getId()))
                .and(dateBetween("taskDate", from, to))
                .and(eq("status", status))
                .and(eq("priority", priority))
                .and(tag(tagFilter))
                .and(text(q, "title", "description"));
        return PageResponse.of(tasks.findAll(spec, Paging.of(page, size, sort, SORTS, DEFAULT_SORT)),
                TaskResponse::of);
    }

    @Transactional(readOnly = true)
    public TaskResponse get(AppUserDetails caller, Long id) {
        Task task = find(id);
        access.checkRead(caller, task.getRecruit());
        return TaskResponse.of(task);
    }

    @Transactional
    public TaskResponse create(AppUserDetails caller, TaskRequest req) {
        User owner = access.requireOwnRecruit(caller);
        Task task = new Task();
        task.setRecruit(owner);
        apply(task, req);
        TaskResponse created = TaskResponse.of(tasks.save(task));
        metrics.entryCreated(AppMetrics.EntryType.TASK);
        return created;
    }

    @Transactional
    public TaskResponse update(AppUserDetails caller, Long id, TaskRequest req) {
        Task task = find(id);
        access.checkWriteEntry(caller, task.getRecruit());
        task.checkVersion(req.version());
        apply(task, req);
        tasks.flush();
        return TaskResponse.of(task);
    }

    @Transactional
    public void delete(AppUserDetails caller, Long id) {
        Task task = find(id);
        access.checkWriteEntry(caller, task.getRecruit());
        tasks.delete(task);
    }

    private void apply(Task task, TaskRequest req) {
        FieldErrors errors = new FieldErrors();
        rules.notBeyondDays(errors, "taskDate", req.taskDate(), EntryRules.TASK_MAX_FUTURE_DAYS);
        errors.throwIfAny();
        task.setTitle(req.title());
        task.setDescription(req.description());
        task.setTaskDate(req.taskDate());
        task.setPriority(req.priority() == null ? TaskPriority.MEDIUM : req.priority());
        task.changeStatus(req.status() == null ? TaskStatus.PLANNED : req.status());
        task.setTimeSpentMinutes(req.timeSpentMinutes());
        task.setTags(TagUtils.normalize(req.tags()));
    }

    private Task find(Long id) {
        return tasks.findById(id).orElseThrow(() -> ApiException.notFound("Task not found"));
    }
}
