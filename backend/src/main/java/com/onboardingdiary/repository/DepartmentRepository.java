package com.onboardingdiary.repository;

import com.onboardingdiary.domain.Department;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DepartmentRepository extends JpaRepository<Department, UUID>, JpaSpecificationExecutor<Department> {
    List<Department> findByActiveTrueOrderByNameAsc();

    Optional<Department> findByCode(String code);

    boolean existsByCodeIgnoreCase(String code);

    List<Department> findByNameIgnoreCase(String name);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from Department d where d.id = :id")
    Optional<Department> findByIdForUpdate(@Param("id") UUID id);

    @Query("select u.department.id, count(u) from User u where u.department.id in :ids group by u.department.id")
    List<Object[]> countUsersByDepartment(@Param("ids") Collection<UUID> ids);

    /** Every reference that blocks deletion (REQUIREMENTS 11.19.3). */
    @Query("""
            select case when
                exists (select 1 from User u where u.department.id = :id)
                or exists (select 1 from Task t where t.department.id = :id)
                or exists (select 1 from Issue i where i.department.id = :id)
                or exists (select 1 from Feedback f where f.department.id = :id)
                or exists (select 1 from AdditionalNote n where n.department.id = :id)
                or exists (select 1 from TaskCategory c where c.department.id = :id)
            then true else false end
            from Department d where d.id = :id
            """)
    Optional<Boolean> isInUse(@Param("id") UUID id);
}
