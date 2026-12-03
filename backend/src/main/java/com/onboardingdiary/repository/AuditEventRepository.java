package com.onboardingdiary.repository;

import com.onboardingdiary.domain.AuditEvent;
import com.onboardingdiary.domain.DiaryEntityType;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AuditEventRepository extends JpaRepository<AuditEvent, UUID> {

    /** Newest first; draft-time rows only when {@code includeDraft}. */
    @EntityGraph(attributePaths = {"actor"})
    @Query(value = "select e from AuditEvent e where e.entityType = :type and e.entityId = :entityId"
            + " and (:includeDraft = true or e.draft = false)",
            countQuery = "select count(e) from AuditEvent e where e.entityType = :type and e.entityId = :entityId"
                    + " and (:includeDraft = true or e.draft = false)")
    Page<AuditEvent> findHistory(@Param("type") DiaryEntityType type, @Param("entityId") UUID entityId,
                                 @Param("includeDraft") boolean includeDraft, Pageable pageable);

    @Modifying(flushAutomatically = true)
    @Query("delete from AuditEvent e where e.entityType = :type and e.entityId = :entityId")
    int deleteForEntity(@Param("type") DiaryEntityType type, @Param("entityId") UUID entityId);
}
