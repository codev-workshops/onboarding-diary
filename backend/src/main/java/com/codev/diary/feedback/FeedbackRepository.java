package com.codev.diary.feedback;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FeedbackRepository extends JpaRepository<Feedback, Long>, JpaSpecificationExecutor<Feedback> {

    @Query("select count(u.id) from User u where u.role = com.codev.diary.security.Role.RECRUIT "
            + "and u.active = true and u.managerId = :managerId")
    long countActiveRecruitsByManagerId(@Param("managerId") Long managerId);

    @Query("select count(u.id) from User u where u.role = com.codev.diary.security.Role.RECRUIT and u.active = true")
    long countAllActiveRecruits();
}
