package com.codev.onboardingdiary.task;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TaskRepository extends JpaRepository<Task, Long>, JpaSpecificationExecutor<Task> {

    long countByRecruitId(Long recruitId);

    long countByRecruitIdAndStatus(Long recruitId, TaskStatus status);

    long countByRecruitIdInAndStatusAndTaskDateBetween(Collection<Long> recruitIds, TaskStatus status,
                                                       LocalDate from, LocalDate to);

    long countByCreatedAtAfter(Instant since);

    @Query("select t from Task t where t.recruit.id in :ids and t.taskDate <= :today "
            + "order by t.taskDate desc, t.createdAt desc")
    List<Task> findRecent(@Param("ids") Collection<Long> recruitIds, @Param("today") LocalDate today,
                          Pageable pageable);

    @Query("select max(t.taskDate) from Task t where t.recruit.id = :id and t.taskDate <= :today")
    LocalDate lastEntryDate(@Param("id") Long recruitId, @Param("today") LocalDate today);

    List<Task> findByRecruitIdAndTaskDateBetweenOrderByTaskDateAscCreatedAtAsc(Long recruitId, LocalDate from,
                                                                              LocalDate to);

    @Query("select t.recruit.id, max(t.taskDate) from Task t where t.recruit.id in :ids and t.taskDate <= :today "
            + "group by t.recruit.id")
    List<Object[]> lastEntryDates(@Param("ids") Collection<Long> recruitIds, @Param("today") LocalDate today);

    @Query("select t.recruit.id, count(t) from Task t where t.recruit.id in :ids and t.status = :status "
            + "and t.taskDate between :from and :to group by t.recruit.id")
    List<Object[]> countPerRecruit(@Param("ids") Collection<Long> recruitIds, @Param("status") TaskStatus status,
                                   @Param("from") LocalDate from, @Param("to") LocalDate to);
}
