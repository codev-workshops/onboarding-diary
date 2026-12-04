package com.onboardingdiary.repository;

import com.onboardingdiary.domain.TimeEntry;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TimeEntryRepository extends JpaRepository<TimeEntry, UUID> {

    @EntityGraph(attributePaths = {"author"})
    @Query("select e from TimeEntry e where e.task.id = :taskId order by e.entryDate desc, e.createdAt desc")
    List<TimeEntry> findByTask(@Param("taskId") UUID taskId);

    @EntityGraph(attributePaths = {"author", "task"})
    @Query("select e from TimeEntry e where e.id = :id")
    java.util.Optional<TimeEntry> findWithRelationsById(@Param("id") UUID id);

    boolean existsByTaskId(UUID taskId);

    /** Total minutes per task, one {@code [taskId, minutes]} row for each task that has entries. */
    @Query("select e.task.id, sum(e.minutes) from TimeEntry e where e.task.id in :taskIds group by e.task.id")
    List<Object[]> sumMinutesByTask(@Param("taskIds") Collection<UUID> taskIds);

    @Modifying(flushAutomatically = true)
    @Query("delete from TimeEntry e where e.task.id = :taskId")
    int deleteByTask(@Param("taskId") UUID taskId);
}
