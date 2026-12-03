package com.onboardingdiary.repository;

import com.onboardingdiary.domain.TaskCategory;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TaskCategoryRepository extends JpaRepository<TaskCategory, UUID>, JpaSpecificationExecutor<TaskCategory> {
    List<TaskCategory> findByActiveTrueOrderByNameAsc();

    Optional<TaskCategory> findByCode(String code);

    boolean existsByCodeIgnoreCase(String code);

    @EntityGraph(attributePaths = "department")
    @Query("select c from TaskCategory c order by c.name")
    List<TaskCategory> findAllWithDepartment();

    /** Active global categories plus active categories of the given department while it is active. */
    @Query("""
            select c from TaskCategory c left join c.department d
            where c.active = true
              and (c.department is null or (d.id = :departmentId and d.active = true))
            order by c.name
            """)
    List<TaskCategory> findSelectable(@Param("departmentId") UUID departmentId);

    @Query("select c from TaskCategory c where lower(c.name) = lower(:name) and c.department is null")
    List<TaskCategory> findGlobalByName(@Param("name") String name);

    @Query("select c from TaskCategory c where lower(c.name) = lower(:name) and c.department.id = :departmentId")
    List<TaskCategory> findByNameInDepartment(@Param("name") String name, @Param("departmentId") UUID departmentId);

    @Query("""
            select c from TaskCategory c
            where c.active = true and c.department is null
            order by c.name
            """)
    List<TaskCategory> findActiveGlobal();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from TaskCategory c where c.id = :id")
    Optional<TaskCategory> findByIdForUpdate(@Param("id") UUID id);

    @Query("select t.category.id, count(t) from Task t where t.category.id in :ids group by t.category.id")
    List<Object[]> countTasksByCategory(@Param("ids") Collection<UUID> ids);

    @Query("select count(t) > 0 from Task t where t.category.id = :id")
    boolean hasTasks(@Param("id") UUID id);
}
