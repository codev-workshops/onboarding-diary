package com.onboardingdiary.repository;

import com.onboardingdiary.domain.AdditionalNote;
import com.onboardingdiary.domain.Department;
import com.onboardingdiary.domain.NoteStatus;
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

public interface AdditionalNoteRepository extends JpaRepository<AdditionalNote, UUID>, JpaSpecificationExecutor<AdditionalNote> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from AdditionalNote a where a.id = :id")
    Optional<AdditionalNote> findByIdForUpdate(@Param("id") UUID id);

    @EntityGraph(attributePaths = {"owner", "department", "manager", "tags"})
    Optional<AdditionalNote> findWithRelationsById(UUID id);

    @Override
    @EntityGraph(attributePaths = {"owner", "department", "manager"})
    Page<AdditionalNote> findAll(Specification<AdditionalNote> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"owner", "department", "manager"})
    List<AdditionalNote> findAll(Specification<AdditionalNote> spec, Sort sort);

    @Query("select distinct n.owner.id from AdditionalNote n where n.manager.id = :managerId")
    List<UUID> findDistinctOwnerIdsByManagerId(@Param("managerId") UUID managerId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update AdditionalNote n set n.manager = :newManager, n.version = n.version + 1 where n.manager.id = :oldManagerId and n.status in :statuses")
    int reassignManagerForStatuses(
            @Param("oldManagerId") UUID oldManagerId,
            @Param("newManager") User newManager,
            @Param("statuses") Collection<NoteStatus> statuses
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update AdditionalNote n set n.manager = :newManager, n.department = :newDepartment, n.version = n.version + 1 where n.owner.id in :ownerIds and n.status in :statuses")
    int reassignManagerAndDepartmentForOwners(
            @Param("ownerIds") Collection<UUID> ownerIds,
            @Param("newManager") User newManager,
            @Param("newDepartment") Department newDepartment,
            @Param("statuses") Collection<NoteStatus> statuses
    );
}
