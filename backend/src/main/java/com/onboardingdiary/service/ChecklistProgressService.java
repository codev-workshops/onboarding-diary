package com.onboardingdiary.service;

import com.onboardingdiary.config.BusinessTime;
import com.onboardingdiary.domain.Checklist;
import com.onboardingdiary.domain.ChecklistRun;
import com.onboardingdiary.domain.Task;
import com.onboardingdiary.domain.TaskStatus;
import com.onboardingdiary.domain.TimeEntry;
import com.onboardingdiary.domain.User;
import com.onboardingdiary.domain.UserRole;
import com.onboardingdiary.dto.ChecklistDtos.ChecklistProgressDto;
import com.onboardingdiary.exception.ForbiddenException;
import com.onboardingdiary.exception.NotFoundException;
import com.onboardingdiary.repository.ChecklistRepository;
import com.onboardingdiary.repository.ChecklistRunRepository;
import com.onboardingdiary.repository.UserRepository;
import com.onboardingdiary.security.AuthenticatedUser;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Tuple;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ChecklistProgressService {

    private final ChecklistRepository checklistRepository;
    private final ChecklistRunRepository checklistRunRepository;
    private final ChecklistPermissionPolicy permissionPolicy;
    private final UserRepository userRepository;
    private final EntityManager entityManager;
    private final BusinessTime businessTime;

    @Transactional(readOnly = true)
    public List<ChecklistProgressDto> getProgressForRecruit(AuthenticatedUser currentUser, UUID recruitId) {
        if (currentUser.role() == UserRole.RECRUIT) {
            if (!currentUser.id().equals(recruitId)) {
                throw new ForbiddenException("FORBIDDEN", "Recruits can only view their own checklist progress.");
            }
        } else if (currentUser.role() == UserRole.MANAGER) {
            User recruit = userRepository.findWithRelationsById(recruitId)
                    .orElseThrow(() -> new ForbiddenException(
                            "RECRUIT_NOT_IN_SCOPE", "You can only view checklist progress for recruits you manage."
                    ));
            if (recruit.getRole() != UserRole.RECRUIT
                    || recruit.getManager() == null
                    || !recruit.getManager().getId().equals(currentUser.id())) {
                throw new ForbiddenException(
                        "RECRUIT_NOT_IN_SCOPE", "You can only view checklist progress for recruits you manage."
                );
            }
        } else if (currentUser.role() != UserRole.ADMIN) {
            throw new ForbiddenException("FORBIDDEN", "You do not have access to checklist progress.");
        }

        List<ChecklistRun> runs = checklistRunRepository.findByRecruitIdOrderByGeneratedAtDesc(recruitId);
        return computeProgressForRuns(runs);
    }

    @Transactional(readOnly = true)
    public List<ChecklistProgressDto> getRunsForChecklist(AuthenticatedUser currentUser, UUID checklistId) {
        Checklist checklist = checklistRepository.findWithDetailsById(checklistId)
                .orElseThrow(() -> new NotFoundException("CHECKLIST_NOT_FOUND", "Checklist not found."));
        permissionPolicy.assertCanAccessChecklist(currentUser, checklist);

        List<ChecklistRun> runs = checklistRunRepository.findByChecklistIdOrderByGeneratedAtDesc(checklistId);
        if (currentUser.role() == UserRole.MANAGER) {
            runs = runs.stream()
                    .filter(r -> r.getRecruit().getManager() != null
                            && r.getRecruit().getManager().getId().equals(currentUser.id()))
                    .toList();
        }
        return computeProgressForRuns(runs);
    }

    public List<ChecklistProgressDto> computeProgressForRuns(List<ChecklistRun> runs) {
        if (runs.isEmpty()) {
            return List.of();
        }
        List<UUID> runIds = runs.stream().map(ChecklistRun::getId).toList();
        LocalDate today = businessTime.today();

        // Single grouped query for task counts, estimate sums, and overdue count
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<Tuple> taskCq = cb.createTupleQuery();
        Root<Task> taskRoot = taskCq.from(Task.class);

        Predicate completedPred = cb.equal(taskRoot.get("status"), TaskStatus.COMPLETED);
        Predicate overduePred = cb.and(
                cb.isNotNull(taskRoot.get("dueDate")),
                cb.lessThan(taskRoot.get("dueDate"), today),
                cb.notEqual(taskRoot.get("status"), TaskStatus.COMPLETED),
                cb.notEqual(taskRoot.get("status"), TaskStatus.DRAFT)
        );

        Expression<Long> completedCountExpr = cb.sum(
                cb.<Long>selectCase().when(completedPred, 1L).otherwise(0L)
        );
        Expression<Long> overdueCountExpr = cb.sum(
                cb.<Long>selectCase().when(overduePred, 1L).otherwise(0L)
        );
        Expression<BigDecimal> totalEstExpr = cb.sum(
                cb.coalesce(taskRoot.<BigDecimal>get("estimateHours"), BigDecimal.ZERO)
        );
        Expression<BigDecimal> completedEstExpr = cb.sum(
                cb.<BigDecimal>selectCase()
                        .when(completedPred, cb.coalesce(taskRoot.<BigDecimal>get("estimateHours"), BigDecimal.ZERO))
                        .otherwise(BigDecimal.ZERO)
        );

        taskCq.multiselect(
                taskRoot.get("checklistRun").get("id"),
                cb.count(taskRoot),
                completedCountExpr,
                totalEstExpr,
                completedEstExpr,
                overdueCountExpr
        );
        taskCq.where(taskRoot.get("checklistRun").get("id").in(runIds));
        taskCq.groupBy(taskRoot.get("checklistRun").get("id"));

        Map<UUID, TaskStats> statsByRun = new HashMap<>();
        for (Tuple t : entityManager.createQuery(taskCq).getResultList()) {
            UUID runId = t.get(0, UUID.class);
            long total = toLong(t.get(1));
            long completed = toLong(t.get(2));
            BigDecimal totalEst = toDecimal(t.get(3));
            BigDecimal completedEst = toDecimal(t.get(4));
            long overdue = toLong(t.get(5));
            statsByRun.put(runId, new TaskStats(total, completed, totalEst, completedEst, overdue));
        }

        // Single grouped query for logged time (minutes -> hours rounded to 2 decimals)
        CriteriaQuery<Tuple> timeCq = cb.createTupleQuery();
        Root<TimeEntry> timeRoot = timeCq.from(TimeEntry.class);
        Join<TimeEntry, Task> timeTask = timeRoot.join("task");
        timeCq.multiselect(
                timeTask.get("checklistRun").get("id"),
                cb.sum(timeRoot.<Integer>get("minutes"))
        );
        timeCq.where(timeTask.get("checklistRun").get("id").in(runIds));
        timeCq.groupBy(timeTask.get("checklistRun").get("id"));

        Map<UUID, BigDecimal> loggedHoursByRun = new HashMap<>();
        for (Tuple t : entityManager.createQuery(timeCq).getResultList()) {
            UUID runId = t.get(0, UUID.class);
            long minutes = toLong(t.get(1));
            BigDecimal hours = BigDecimal.valueOf(minutes)
                    .divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP);
            loggedHoursByRun.put(runId, hours);
        }

        return runs.stream().map(run -> {
            TaskStats st = statsByRun.getOrDefault(run.getId(), TaskStats.EMPTY);
            BigDecimal logged = loggedHoursByRun.getOrDefault(run.getId(), BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
            return new ChecklistProgressDto(
                    run.getId(),
                    run.getChecklist().getId(),
                    run.getChecklist().getName(),
                    run.getRecruit().getId(),
                    run.getRecruit().getName(),
                    run.getMode(),
                    run.getGeneratedBy() == null ? "System" : run.getGeneratedBy().getName(),
                    run.getGeneratedAt(),
                    st.totalTasks(),
                    st.completedTasks(),
                    st.totalEstimateHours(),
                    st.completedEstimateHours(),
                    logged,
                    st.overdueTasks()
            );
        }).toList();
    }

    private static long toLong(Object val) {
        return val instanceof Number n ? n.longValue() : 0L;
    }

    private static BigDecimal toDecimal(Object val) {
        if (val instanceof BigDecimal bd) {
            return bd.setScale(2, RoundingMode.HALF_UP);
        }
        if (val instanceof Number n) {
            return BigDecimal.valueOf(n.doubleValue()).setScale(2, RoundingMode.HALF_UP);
        }
        return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
    }

    private record TaskStats(
            long totalTasks,
            long completedTasks,
            BigDecimal totalEstimateHours,
            BigDecimal completedEstimateHours,
            long overdueTasks
    ) {
        static final TaskStats EMPTY = new TaskStats(
                0, 0,
                BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP),
                BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP),
                0
        );
    }
}
