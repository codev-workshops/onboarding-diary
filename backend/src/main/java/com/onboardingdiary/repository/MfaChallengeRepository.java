package com.onboardingdiary.repository;

import com.onboardingdiary.domain.MfaChallenge;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MfaChallengeRepository extends JpaRepository<MfaChallenge, UUID> {

    Optional<MfaChallenge> findByTokenHash(String tokenHash);

    @Modifying(flushAutomatically = true)
    @Query("update MfaChallenge c set c.failedAttempts = c.failedAttempts + 1 "
            + "where c.id = :id and c.failedAttempts < :max and c.consumedAt is null")
    int incrementFailedAttempts(@Param("id") UUID id, @Param("max") int max);

    @Modifying(flushAutomatically = true)
    @Query("update MfaChallenge c set c.consumedAt = :now "
            + "where c.id = :id and c.consumedAt is null and c.failedAttempts < :max")
    int consume(@Param("id") UUID id, @Param("now") Instant now, @Param("max") int max);

    @Query("select c.failedAttempts from MfaChallenge c where c.id = :id")
    int findFailedAttempts(@Param("id") UUID id);

    @Modifying(flushAutomatically = true)
    @Query("update MfaChallenge c set c.pendingSecretEncrypted = :secret where c.id = :id and c.consumedAt is null")
    int setPendingSecret(@Param("id") UUID id, @Param("secret") String secret);

    @Modifying
    @Query("delete from MfaChallenge c where c.expiresAt < :now or c.consumedAt is not null")
    int deleteExpiredOrConsumed(@Param("now") Instant now);
}
