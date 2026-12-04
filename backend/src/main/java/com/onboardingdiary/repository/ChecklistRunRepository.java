package com.onboardingdiary.repository;

import com.onboardingdiary.domain.ChecklistRun;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ChecklistRunRepository extends JpaRepository<ChecklistRun, UUID> {

    boolean existsByChecklistId(UUID checklistId);

    long countByChecklistId(UUID checklistId);

    @Query("select r.checklist.id, count(r) from ChecklistRun r where r.checklist.id in :ids group by r.checklist.id")
    List<Object[]> countByChecklistIds(@Param("ids") List<UUID> ids);

    @Query("select r.checklist.id from ChecklistRun r where r.recruit.id = :recruitId")
    List<UUID> findChecklistIdsByRecruitId(@Param("recruitId") UUID recruitId);

    @Query("select r.recruit.id from ChecklistRun r where r.checklist.id = :checklistId")
    List<UUID> findRecruitIdsByChecklistId(@Param("checklistId") UUID checklistId);

    @EntityGraph(attributePaths = {"checklist", "recruit", "generatedBy"})
    List<ChecklistRun> findByChecklistIdOrderByGeneratedAtDesc(UUID checklistId);

    @EntityGraph(attributePaths = {"checklist", "recruit", "generatedBy"})
    List<ChecklistRun> findByRecruitIdOrderByGeneratedAtDesc(UUID recruitId);

    @Query("select distinct r.checklist.id, r.checklist.name from ChecklistRun r "
            + "where r.recruit.id = :recruitId order by r.checklist.name asc")
    List<Object[]> findDistinctChecklistsForRecruit(@Param("recruitId") UUID recruitId);

    @Query("select distinct r.checklist.id, r.checklist.name from ChecklistRun r "
            + "join Task t on t.checklistRun = r "
            + "where t.manager.id = :managerId and t.status <> com.onboardingdiary.domain.TaskStatus.DRAFT "
            + "order by r.checklist.name asc")
    List<Object[]> findDistinctChecklistsForManager(@Param("managerId") UUID managerId);

    @Query("select distinct r.checklist.id, r.checklist.name from ChecklistRun r "
            + "order by r.checklist.name asc")
    List<Object[]> findAllDistinctRunChecklists();
}
