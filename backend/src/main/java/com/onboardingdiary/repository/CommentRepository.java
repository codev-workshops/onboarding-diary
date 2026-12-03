package com.onboardingdiary.repository;

import com.onboardingdiary.domain.Comment;
import com.onboardingdiary.domain.DiaryEntityType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CommentRepository extends JpaRepository<Comment, UUID> {

    @EntityGraph(attributePaths = {"author"})
    @Query("select c from Comment c where c.entityType = :type and c.entityId = :entityId and c.deletedAt is null"
            + " order by c.createdAt, c.id")
    List<Comment> findActive(@Param("type") DiaryEntityType type, @Param("entityId") UUID entityId);

    @EntityGraph(attributePaths = {"author"})
    @Query("select c from Comment c where c.id = :id and c.deletedAt is null")
    Optional<Comment> findActiveById(@Param("id") UUID id);

    /** Includes withdrawn (soft-deleted) comments: a record that was ever discussed keeps its history. */
    @Query("select count(c) > 0 from Comment c where c.entityType = :type and c.entityId = :entityId")
    boolean existsForEntity(@Param("type") DiaryEntityType type, @Param("entityId") UUID entityId);

    @Modifying(flushAutomatically = true)
    @Query("delete from Comment c where c.entityType = :type and c.entityId = :entityId")
    int deleteForEntity(@Param("type") DiaryEntityType type, @Param("entityId") UUID entityId);
}
