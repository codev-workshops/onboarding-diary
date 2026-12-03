package com.onboardingdiary.repository;

import com.onboardingdiary.domain.Department;
import com.onboardingdiary.domain.Issue;
import com.onboardingdiary.domain.IssueStatus;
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
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface IssueRepository extends JpaRepository<Issue, UUID>, JpaSpecificationExecutor<Issue> {

    @EntityGraph(attributePaths = {"owner", "department", "manager"})
    Optional<Issue> findWithRelationsById(UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Issue i where i.id = :id")
    Optional<Issue> findByIdForUpdate(@Param("id") UUID id);

    @Override
    @EntityGraph(attributePaths = {"owner", "department", "manager"})
    Page<Issue> findAll(Specification<Issue> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"owner", "department", "manager"})
    List<Issue> findAll(Specification<Issue> spec, Sort sort);

    @Query("select distinct i.owner.id from Issue i where i.manager.id = :managerId")
    List<UUID> findDistinctOwnerIdsByManagerId(@Param("managerId") UUID managerId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Issue i set i.manager = :newManager, i.version = i.version + 1 where i.manager.id = :oldManagerId and i.status in :statuses")
    int reassignManagerForStatuses(
            @Param("oldManagerId") UUID oldManagerId,
            @Param("newManager") User newManager,
            @Param("statuses") Collection<IssueStatus> statuses
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Issue i set i.manager = :newManager, i.department = :newDepartment, i.version = i.version + 1 where i.owner.id in :ownerIds and i.status in :statuses")
    int reassignManagerAndDepartmentForOwners(
            @Param("ownerIds") Collection<UUID> ownerIds,
            @Param("newManager") User newManager,
            @Param("newDepartment") Department newDepartment,
            @Param("statuses") Collection<IssueStatus> statuses
    );
}
