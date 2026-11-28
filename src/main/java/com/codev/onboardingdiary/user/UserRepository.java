package com.codev.onboardingdiary.user;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, Long>, JpaSpecificationExecutor<User> {

    Optional<User> findByUsername(String username);

    Optional<User> findByEmail(String email);

    boolean existsByUsername(String username);

    boolean existsByEmail(String email);

    boolean existsByEmailAndIdNot(String email, Long id);

    boolean existsByUsernameAndIdNot(String username, Long id);

    List<User> findByManager_IdOrderByFullNameAsc(Long managerId);

    long countByManager_Id(Long managerId);

    long countByRole(Role role);

    long countByEnabledFalse();

    long countByRoleAndManagerIsNull(Role role);

    List<User> findByRoleAndEnabledTrueOrderByFullNameAsc(Role role);

    @Modifying
    @Query("update User u set u.lastLoginAt = :at where u.id = :id")
    void updateLastLogin(@Param("id") Long id, @Param("at") Instant at);

    @Query("select u.manager.id, count(u) from User u where u.manager is not null group by u.manager.id")
    List<Object[]> countRecruitsPerManager();
}
