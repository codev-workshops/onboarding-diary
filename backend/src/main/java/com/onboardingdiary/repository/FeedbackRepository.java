package com.onboardingdiary.repository;

import com.onboardingdiary.domain.Department;
import com.onboardingdiary.domain.Feedback;
import com.onboardingdiary.domain.FeedbackStatus;
import com.onboardingdiary.domain.User;
import jakarta.persistence.LockModeType;
import java.util.Collection;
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
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FeedbackRepository extends JpaRepository<Feedback, UUID>, JpaSpecificationExecutor<Feedback> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select f from Feedback f where f.id = :id")
    Optional<Feedback> findByIdForUpdate(@Param("id") UUID id);

    @EntityGraph(attributePaths = {"owner", "department", "manager"})
    Optional<Feedback> findWithRelationsById(UUID id);

    @Override
    @EntityGraph(attributePaths = {"owner", "department", "manager"})
    Page<Feedback> findAll(Specification<Feedback> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"owner", "department", "manager"})
    List<Feedback> findAll(Specification<Feedback> spec, Sort sort);

    @Query("select distinct f.owner.id from Feedback f where f.manager.id = :managerId")
    List<UUID> findDistinctOwnerIdsByManagerId(@Param("managerId") UUID managerId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Feedback f set f.manager = :newManager, f.version = f.version + 1 where f.manager.id = :oldManagerId and f.status in :statuses")
    int reassignManagerForStatuses(
            @Param("oldManagerId") UUID oldManagerId,
            @Param("newManager") User newManager,
            @Param("statuses") Collection<FeedbackStatus> statuses
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Feedback f set f.manager = :newManager, f.department = :newDepartment, f.version = f.version + 1 where f.owner.id in :ownerIds and f.status in :statuses")
    int reassignManagerAndDepartmentForOwners(
            @Param("ownerIds") Collection<UUID> ownerIds,
            @Param("newManager") User newManager,
            @Param("newDepartment") Department newDepartment,
            @Param("statuses") Collection<FeedbackStatus> statuses
    );
}
