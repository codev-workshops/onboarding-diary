package com.onboardingdiary.repository;

import com.onboardingdiary.domain.IssueStatus;
import com.onboardingdiary.domain.TaskIssueLink;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TaskIssueLinkRepository extends JpaRepository<TaskIssueLink, TaskIssueLink.Key> {

    @EntityGraph(attributePaths = {"issue"})
    @Query("select l from TaskIssueLink l where l.task.id = :taskId order by l.createdAt")
    List<TaskIssueLink> findByTaskId(@Param("taskId") UUID taskId);

    @EntityGraph(attributePaths = {"task"})
    @Query("select l from TaskIssueLink l where l.issue.id = :issueId order by l.createdAt")
    List<TaskIssueLink> findByIssueId(@Param("issueId") UUID issueId);

    @Query("select count(l) from TaskIssueLink l where l.task.id = :taskId and l.issue.status in :statuses")
    long countByTaskIdAndIssueStatusIn(@Param("taskId") UUID taskId, @Param("statuses") Collection<IssueStatus> statuses);

    @Query("select count(l) > 0 from TaskIssueLink l where l.task.id = :taskId")
    boolean existsByTaskId(@Param("taskId") UUID taskId);

    @Query("select l.task.id from TaskIssueLink l where l.issue.id = :issueId order by l.task.id")
    List<UUID> findTaskIdsByIssueId(@Param("issueId") UUID issueId);
}
