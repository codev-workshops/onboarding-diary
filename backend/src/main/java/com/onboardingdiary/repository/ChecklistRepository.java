package com.onboardingdiary.repository;

import com.onboardingdiary.domain.Checklist;
import com.onboardingdiary.domain.ChecklistCreationMode;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ChecklistRepository extends JpaRepository<Checklist, UUID>, JpaSpecificationExecutor<Checklist> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Checklist c where c.id = :id")
    Optional<Checklist> findByIdForUpdate(@Param("id") UUID id);

    @EntityGraph(attributePaths = {"department", "createdBy", "items", "items.category"})
    Optional<Checklist> findWithDetailsById(UUID id);

    boolean existsByDepartmentIdAndNameKey(UUID departmentId, String nameKey);

    boolean existsByDepartmentIdAndNameKeyAndIdNot(UUID departmentId, String nameKey, UUID id);

    @Query("select c from Checklist c "
            + "where c.department.id = :departmentId "
            + "and c.creationMode = :mode "
            + "and c.enabled = true "
            + "order by c.id asc")
    List<Checklist> findEnabledByDepartmentAndModeOrderById(
            @Param("departmentId") UUID departmentId,
            @Param("mode") ChecklistCreationMode mode
    );
}
