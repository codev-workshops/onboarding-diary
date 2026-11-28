package com.codev.onboardingdiary.feedback;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FeedbackNoteRepository extends JpaRepository<FeedbackNote, Long>,
        JpaSpecificationExecutor<FeedbackNote> {

    long countByRecruitId(Long recruitId);

    long countByAuthorId(Long authorId);

    long countByRecruitIdAndFeedbackDateGreaterThanEqual(Long recruitId, LocalDate since);

    long countByCreatedAtAfter(Instant since);

    @Query("select f from FeedbackNote f join fetch f.author where f.recruit.id in :ids "
            + "order by f.feedbackDate desc, f.createdAt desc")
    List<FeedbackNote> findRecent(@Param("ids") Collection<Long> recruitIds, Pageable pageable);

    @Query("select max(f.feedbackDate) from FeedbackNote f where f.recruit.id = :id")
    LocalDate lastEntryDate(@Param("id") Long recruitId);

    @Query("select f from FeedbackNote f join fetch f.author where f.recruit.id = :id "
            + "and f.feedbackDate between :from and :to order by f.feedbackDate asc, f.createdAt asc")
    List<FeedbackNote> findForReport(@Param("id") Long recruitId, @Param("from") LocalDate from,
                                     @Param("to") LocalDate to);

    @Query("select f.recruit.id, max(f.feedbackDate) from FeedbackNote f where f.recruit.id in :ids "
            + "group by f.recruit.id")
    List<Object[]> lastEntryDates(@Param("ids") Collection<Long> recruitIds);
}
