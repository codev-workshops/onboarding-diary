package com.onboardingdiary.repository;

import com.onboardingdiary.domain.AccountStatus;
import com.onboardingdiary.domain.User;
import com.onboardingdiary.domain.UserRole;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface UserRepository extends JpaRepository<User, UUID>, JpaSpecificationExecutor<User> {
    @EntityGraph(attributePaths = {"department", "manager"})
    Optional<User> findWithRelationsById(UUID id);

    @EntityGraph(attributePaths = {"department", "manager"})
    Optional<User> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    long countByRoleAndAccountStatus(UserRole role, AccountStatus accountStatus);

    List<User> findByDepartmentIdAndRoleAndAccountStatus(UUID departmentId, UserRole role, AccountStatus accountStatus);
}
