package com.onboardingdiary.repository;

import com.onboardingdiary.domain.UserRecoveryCode;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRecoveryCodeRepository extends JpaRepository<UserRecoveryCode, UUID> {

    List<UserRecoveryCode> findByUserIdAndUsedAtIsNull(UUID userId);

    long countByUserIdAndUsedAtIsNull(UUID userId);

    @Modifying(flushAutomatically = true)
    @Query("update UserRecoveryCode c set c.usedAt = :now where c.id = :id and c.usedAt is null")
    int markUsed(@Param("id") UUID id, @Param("now") Instant now);

    @Modifying(flushAutomatically = true)
    @Query("delete from UserRecoveryCode c where c.userId = :userId")
    int deleteByUserIdBulk(@Param("userId") UUID userId);
}
