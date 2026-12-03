package com.onboardingdiary.repository;

import com.onboardingdiary.domain.AdminNotification;
import com.onboardingdiary.domain.User;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AdminNotificationRepository extends JpaRepository<AdminNotification, UUID> {

    @EntityGraph(attributePaths = "acknowledgedBy")
    @Query("SELECT n FROM AdminNotification n")
    Page<AdminNotification> findAllWithAcknowledger(Pageable pageable);

    @EntityGraph(attributePaths = "acknowledgedBy")
    @Query("SELECT n FROM AdminNotification n WHERE n.acknowledgedAt IS NULL")
    Page<AdminNotification> findUnacknowledged(Pageable pageable);

    @EntityGraph(attributePaths = "acknowledgedBy")
    @Query("SELECT n FROM AdminNotification n WHERE n.acknowledgedAt IS NOT NULL")
    Page<AdminNotification> findAcknowledged(Pageable pageable);

    long countByAcknowledgedAtIsNull();

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE AdminNotification n SET n.acknowledgedAt = :now, n.acknowledgedBy = :admin, "
            + "n.version = n.version + 1 WHERE n.id = :id AND n.acknowledgedAt IS NULL")
    int acknowledge(@Param("id") UUID id, @Param("admin") User admin, @Param("now") Instant now);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE AdminNotification n SET n.acknowledgedAt = :now, n.acknowledgedBy = :admin, "
            + "n.version = n.version + 1 WHERE n.acknowledgedAt IS NULL")
    int acknowledgeAll(@Param("admin") User admin, @Param("now") Instant now);
}
