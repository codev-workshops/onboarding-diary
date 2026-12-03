package com.onboardingdiary.repository;

import com.onboardingdiary.domain.UserTotp;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserTotpRepository extends JpaRepository<UserTotp, UUID> {

    Optional<UserTotp> findByUserId(UUID userId);

    @Query("select t.userId from UserTotp t where t.userId in :userIds and t.enrolledAt is not null")
    List<UUID> findEnrolledUserIds(@Param("userIds") Collection<UUID> userIds);

    /** Replay guard: succeeds only for a time step later than the last accepted one. */
    @Modifying(flushAutomatically = true)
    @Query("update UserTotp t set t.lastUsedStep = :step, t.version = t.version + 1 "
            + "where t.id = :id and t.secretEncrypted = :secret and t.lastUsedStep < :step")
    int advanceLastUsedStep(@Param("id") UUID id, @Param("secret") String secretEncrypted, @Param("step") long step);

    @Modifying(flushAutomatically = true)
    @Query("update UserTotp t set t.stepUpFailures = t.stepUpFailures + 1, t.version = t.version + 1 where t.id = :id")
    int incrementStepUpFailures(@Param("id") UUID id);

    @Modifying(flushAutomatically = true)
    @Query("update UserTotp t set t.stepUpFailures = 0, t.version = t.version + 1 "
            + "where t.id = :id and t.stepUpFailures >= :min")
    int resetStepUpFailures(@Param("id") UUID id, @Param("min") int min);

    @Query("select t.stepUpFailures from UserTotp t where t.id = :id")
    int findStepUpFailures(@Param("id") UUID id);

    @Modifying(flushAutomatically = true)
    @Query("delete from UserTotp t where t.userId = :userId")
    int deleteByUserIdBulk(@Param("userId") UUID userId);

    @Modifying
    @Query("delete from UserTotp t where t.enrolledAt is null and t.pendingExpiresAt < :now")
    int deleteExpiredUnfinishedSetups(@Param("now") Instant now);

    @Modifying
    @Query("update UserTotp t set t.pendingSecretEncrypted = null, t.pendingExpiresAt = null, t.version = t.version + 1 "
            + "where t.enrolledAt is not null and t.pendingExpiresAt < :now")
    int clearExpiredPendingDeviceChanges(@Param("now") Instant now);
}
