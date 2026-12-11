package com.codev.diary.auth;

import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface PasswordResetTokenRepository extends JpaRepository<PasswordResetToken, Long> {

    Optional<PasswordResetToken> findByTokenHash(String tokenHash);

    /** Atomically consumes one token; returns 0 if it was already used (e.g. by a concurrent request) or expired. */
    @Modifying
    @Query("update PasswordResetToken t set t.usedAt = :now"
            + " where t.id = :id and t.usedAt is null and t.expiresAt > :now")
    int markUsedIfUsable(@Param("id") Long id, @Param("now") Instant now);

    @Modifying
    @Query("update PasswordResetToken t set t.usedAt = :now where t.userId = :userId and t.usedAt is null")
    int invalidateUnusedForUser(@Param("userId") Long userId, @Param("now") Instant now);
}
