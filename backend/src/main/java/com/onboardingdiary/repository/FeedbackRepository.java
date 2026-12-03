package com.onboardingdiary.repository;

import com.onboardingdiary.domain.Department;
import com.onboardingdiary.domain.Feedback;
import com.onboardingdiary.domain.FeedbackStatus;
import com.onboardingdiary.domain.User;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FeedbackRepository extends JpaRepository<Feedback, UUID>, JpaSpecificationExecutor<Feedback> {

    @Query("select distinct f.owner.id from Feedback f where f.manager.id = :managerId")
    List<UUID> findDistinctOwnerIdsByManagerId(@Param("managerId") UUID managerId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Feedback f set f.manager = :newManager where f.manager.id = :oldManagerId and f.status in :statuses")
    int reassignManagerForStatuses(
            @Param("oldManagerId") UUID oldManagerId,
            @Param("newManager") User newManager,
            @Param("statuses") Collection<FeedbackStatus> statuses
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Feedback f set f.manager = :newManager, f.department = :newDepartment where f.owner.id in :ownerIds and f.status in :statuses")
    int reassignManagerAndDepartmentForOwners(
            @Param("ownerIds") Collection<UUID> ownerIds,
            @Param("newManager") User newManager,
            @Param("newDepartment") Department newDepartment,
            @Param("statuses") Collection<FeedbackStatus> statuses
    );
}
