package com.codev.onboardingdiary.note;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GeneralNoteRepository extends JpaRepository<GeneralNote, Long>, JpaSpecificationExecutor<GeneralNote> {

    long countByRecruitId(Long recruitId);

    long countByCreatedAtAfter(Instant since);

    @Query("select n from GeneralNote n where n.recruit.id in :ids order by n.noteDate desc, n.createdAt desc")
    List<GeneralNote> findRecent(@Param("ids") Collection<Long> recruitIds, Pageable pageable);

    @Query("select max(n.noteDate) from GeneralNote n where n.recruit.id = :id")
    LocalDate lastEntryDate(@Param("id") Long recruitId);

    List<GeneralNote> findByRecruitIdAndNoteDateBetweenOrderByNoteDateAscCreatedAtAsc(Long recruitId, LocalDate from,
                                                                                     LocalDate to);

    @Query("select n.recruit.id, max(n.noteDate) from GeneralNote n where n.recruit.id in :ids group by n.recruit.id")
    List<Object[]> lastEntryDates(@Param("ids") Collection<Long> recruitIds);
}
