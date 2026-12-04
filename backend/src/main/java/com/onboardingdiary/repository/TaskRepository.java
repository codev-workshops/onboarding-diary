package com.onboardingdiary.repository;

import com.onboardingdiary.domain.Department;
import com.onboardingdiary.domain.Task;
import com.onboardingdiary.domain.TaskStatus;
import com.onboardingdiary.domain.User;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TaskRepository extends JpaRepository<Task, UUID>, JpaSpecificationExecutor<Task> {

    @EntityGraph(attributePaths = {"creator", "assignee", "category", "department", "manager", "checklistRun", "checklistRun.checklist"})
    Optional<Task> findWithRelationsById(UUID id);

    /** Locks tasks in id order (ADR-29: issue first, then tasks by id). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Task t where t.id in :ids order by t.id")
    List<Task> findAllByIdForUpdate(@Param("ids") Collection<UUID> ids);

    @Override
    @EntityGraph(attributePaths = {"creator", "assignee", "category", "department", "manager", "checklistRun", "checklistRun.checklist"})
    Page<Task> findAll(Specification<Task> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"creator", "assignee", "category", "department", "manager", "checklistRun", "checklistRun.checklist"})
    List<Task> findAll(Specification<Task> spec, Sort sort);

    @Query("select distinct t.assignee.id from Task t where t.manager.id = :managerId")
    List<UUID> findDistinctAssigneeIdsByManagerId(@Param("managerId") UUID managerId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Task t set t.manager = :newManager, t.version = t.version + 1 where t.manager.id = :oldManagerId and t.status in :statuses")
    int reassignManagerForStatuses(
            @Param("oldManagerId") UUID oldManagerId,
            @Param("newManager") User newManager,
            @Param("statuses") Collection<TaskStatus> statuses
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Task t set t.manager = :newManager, t.department = :newDepartment, t.version = t.version + 1 where t.assignee.id in :assigneeIds and t.status in :statuses")
    int reassignManagerAndDepartmentForAssignees(
            @Param("assigneeIds") Collection<UUID> assigneeIds,
            @Param("newManager") User newManager,
            @Param("newDepartment") Department newDepartment,
            @Param("statuses") Collection<TaskStatus> statuses
    );
}
