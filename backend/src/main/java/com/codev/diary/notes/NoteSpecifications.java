package com.codev.diary.notes;

import jakarta.persistence.criteria.Predicate;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import org.springframework.data.jpa.domain.Specification;

/** JPA Criteria specifications enforcing G9 privacy visibility and search filters for notes. */
final class NoteSpecifications {

    private NoteSpecifications() {}

    /**
     * Combines G9 visibility (own notes plus, for managers, shared notes of assigned recruits) with optional
     * {@code authorId}, {@code from}/{@code to} date bounds, and case-insensitive {@code q} title/body search.
     */
    static Specification<Note> filter(
            Long callerId,
            Collection<Long> teamRecruitIds,
            Long authorId,
            LocalDate from,
            LocalDate to,
            String q) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            Predicate ownNotes = cb.equal(root.get("authorId"), callerId);
            if (teamRecruitIds != null && !teamRecruitIds.isEmpty()) {
                Predicate sharedTeamNotes =
                        cb.and(root.get("authorId").in(teamRecruitIds), cb.isFalse(root.get("isPrivate")));
                predicates.add(cb.or(ownNotes, sharedTeamNotes));
            } else {
                predicates.add(ownNotes);
            }

            if (authorId != null) {
                predicates.add(cb.equal(root.get("authorId"), authorId));
            }
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("entryDate"), from));
            }
            if (to != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("entryDate"), to));
            }
            if (q != null && !q.isBlank()) {
                String pattern = "%" + escapeLike(q.trim().toLowerCase(Locale.ROOT)) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("title")), pattern, '\\'),
                        cb.like(cb.lower(root.get("body").cast(String.class)), pattern, '\\')));
            }

            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
