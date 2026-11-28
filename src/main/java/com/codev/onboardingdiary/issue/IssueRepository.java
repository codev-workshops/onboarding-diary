package com.codev.onboardingdiary.issue;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface IssueRepository extends JpaRepository<Issue, Long>, JpaSpecificationExecutor<Issue> {

    long countByRecruitId(Long recruitId);

    long countByRecruitIdInAndStatusNot(Collection<Long> recruitIds, IssueStatus status);

    long countByRecruitIdInAndStatusNotAndSeverityIn(Collection<Long> recruitIds, IssueStatus status,
                                                     Collection<IssueSeverity> severities);

    long countByCreatedAtAfter(Instant since);

    @Query("select i from Issue i where i.recruit.id in :ids order by i.issueDate desc, i.createdAt desc")
    List<Issue> findRecent(@Param("ids") Collection<Long> recruitIds, Pageable pageable);

    @Query("select max(i.issueDate) from Issue i where i.recruit.id = :id")
    LocalDate lastEntryDate(@Param("id") Long recruitId);

    List<Issue> findByRecruitIdAndIssueDateBetweenOrderByIssueDateAscCreatedAtAsc(Long recruitId, LocalDate from,
                                                                                 LocalDate to);

    @Query("select i.recruit.id, max(i.issueDate) from Issue i where i.recruit.id in :ids group by i.recruit.id")
    List<Object[]> lastEntryDates(@Param("ids") Collection<Long> recruitIds);

    /** Rows of (recruitId, severity, count) for issues not in the given status. */
    @Query("select i.recruit.id, i.severity, count(i) from Issue i where i.recruit.id in :ids and i.status <> :status "
            + "group by i.recruit.id, i.severity")
    List<Object[]> countBySeverityPerRecruit(@Param("ids") Collection<Long> recruitIds,
                                             @Param("status") IssueStatus status);
}
