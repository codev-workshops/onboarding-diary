package com.onboardingdiary.repository;

import com.onboardingdiary.domain.ChecklistItem;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ChecklistItemRepository extends JpaRepository<ChecklistItem, UUID> {

    @Query("select count(i) > 0 from ChecklistItem i where i.category.id = :categoryId and i.checklist.enabled = true")
    boolean existsByCategoryIdAndChecklistEnabledTrue(@Param("categoryId") UUID categoryId);

    boolean existsByCategoryId(UUID categoryId);

    @Modifying
    @Query("update ChecklistItem i set i.category = null where i.category.id = :categoryId "
            + "and i.checklist.id in (select c.id from Checklist c where c.enabled = false)")
    int clearCategoryOnDisabledChecklists(@Param("categoryId") UUID categoryId);

    @Query("select i.checklist.id, count(i) from ChecklistItem i where i.checklist.id in :ids group by i.checklist.id")
    List<Object[]> countByChecklistIds(@Param("ids") List<UUID> ids);
}
