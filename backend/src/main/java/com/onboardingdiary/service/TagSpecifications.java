package com.onboardingdiary.service;

import com.onboardingdiary.domain.TagMatchMode;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import java.util.List;

/** Portable multi-tag filter predicates (EXISTS for ANY, COUNT DISTINCT for ALL; ADR-34 / Section 23.5). */
public final class TagSpecifications {

    private TagSpecifications() {
    }

    public static <T> Predicate hasTags(
            Root<T> root,
            CriteriaQuery<?> cq,
            CriteriaBuilder cb,
            List<String> normalizedTags,
            TagMatchMode matchMode
    ) {
        if (normalizedTags == null || normalizedTags.isEmpty()) {
            return cb.conjunction();
        }
        TagMatchMode effective = matchMode != null ? matchMode : TagMatchMode.ANY;
        Subquery<Long> sq = cq.subquery(Long.class);
        Root<T> subRoot = sq.correlate(root);
        Join<T, String> tagJoin = subRoot.join("tags");
        if (effective == TagMatchMode.ALL && normalizedTags.size() > 1) {
            sq.select(cb.countDistinct(tagJoin)).where(tagJoin.in(normalizedTags));
            return cb.equal(sq, (long) normalizedTags.size());
        }
        sq.select(cb.literal(1L)).where(tagJoin.in(normalizedTags));
        return cb.exists(sq);
    }
}
