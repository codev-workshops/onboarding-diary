package com.onboardingdiary.repository;

import com.onboardingdiary.domain.PasswordResetToken;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PasswordResetTokenRepository extends JpaRepository<PasswordResetToken, UUID> {

    Optional<PasswordResetToken> findByUserId(UUID userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select v from PasswordResetToken v where v.userId = :userId")
    Optional<PasswordResetToken> findByUserIdForUpdate(@Param("userId") UUID userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select v from PasswordResetToken v where v.tokenHash = :hash")
    Optional<PasswordResetToken> findByTokenHashForUpdate(@Param("hash") String hash);

    Optional<PasswordResetToken> findByTokenHash(String hash);

    @Modifying
    @Query("delete from PasswordResetToken t where (t.tokenHash is null or t.expiresAt is null or t.expiresAt < :now) "
            + "and (t.sendsDay is null or t.sendsDay < :today)")
    int deleteSpent(@Param("now") Instant now, @Param("today") LocalDate today);
}
