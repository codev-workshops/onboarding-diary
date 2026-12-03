package com.onboardingdiary.repository;

import com.onboardingdiary.domain.EmailVerification;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EmailVerificationRepository extends JpaRepository<EmailVerification, UUID> {

    Optional<EmailVerification> findByUserId(UUID userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select v from EmailVerification v where v.userId = :userId")
    Optional<EmailVerification> findByUserIdForUpdate(@Param("userId") UUID userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select v from EmailVerification v where v.tokenHash = :hash")
    Optional<EmailVerification> findByTokenHashForUpdate(@Param("hash") String hash);

    Optional<EmailVerification> findByTokenHash(String hash);

    List<EmailVerification> findByUserIdIn(Collection<UUID> userIds);
}
