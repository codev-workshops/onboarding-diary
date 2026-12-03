package com.onboardingdiary.repository;

import com.onboardingdiary.domain.AccountStatus;
import com.onboardingdiary.domain.User;
import com.onboardingdiary.domain.UserRole;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, UUID>, JpaSpecificationExecutor<User> {
    @EntityGraph(attributePaths = {"department", "manager"})
    Optional<User> findWithRelationsById(UUID id);

    @EntityGraph(attributePaths = {"department", "manager"})
    Optional<User> findByEmailIgnoreCase(String email);

    @Override
    @EntityGraph(attributePaths = {"department", "manager"})
    Page<User> findAll(Specification<User> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"department", "manager"})
    List<User> findAll(Specification<User> spec, Sort sort);

    boolean existsByEmailIgnoreCase(String email);

    long countByRole(UserRole role);

    long countByRoleAndAccountStatus(UserRole role, AccountStatus accountStatus);

    long countByManagerIdAndRoleAndAccountStatus(UUID managerId, UserRole role, AccountStatus accountStatus);

    List<User> findByDepartmentIdAndRoleAndAccountStatus(UUID departmentId, UserRole role, AccountStatus accountStatus);

    List<User> findByDepartmentIdAndRoleAndAccountStatusAndManagerIsNull(
            UUID departmentId,
            UserRole role,
            AccountStatus accountStatus
    );

    List<User> findByManagerIdAndRoleAndAccountStatus(UUID managerId, UserRole role, AccountStatus accountStatus);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id")
    Optional<User> findByIdForUpdate(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.role = :role and u.accountStatus = :status")
    List<User> findByRoleAndAccountStatusForUpdate(
            @Param("role") UserRole role,
            @Param("status") AccountStatus status
    );
}
