package com.codev.diary.users;

import com.codev.diary.security.Role;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, Long>, JpaSpecificationExecutor<User> {

    Optional<User> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    List<User> findByManagerId(Long managerId);

    Page<User> findByManagerId(Long managerId, Pageable pageable);

    Page<User> findByRole(Role role, Pageable pageable);

    boolean existsByIdAndManagerId(Long id, Long managerId);

    long countByRoleAndActiveTrue(Role role);

    @Query("select u.id from User u where u.managerId = :managerId")
    List<Long> findIdsByManagerId(@Param("managerId") Long managerId);
}
