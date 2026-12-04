package com.onboardingdiary.service;

import com.onboardingdiary.domain.UserRole;
import com.onboardingdiary.security.AuthenticatedUser;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class TagService {

    private static final int SUGGEST_LIMIT = 10;

    private final EntityManager entityManager;

    /**
     * Returns up to 10 distinct tags already used by the caller on records they can edit,
     * filtered by case-insensitive prefix match (US-71, Section 23.5).
     */
    @Transactional(readOnly = true)
    public List<String> suggest(AuthenticatedUser currentUser, String prefix) {
        if (currentUser.role() != UserRole.RECRUIT && currentUser.role() != UserRole.MANAGER) {
            return List.of();
        }
        String normalizedPrefix = prefix == null ? "" : prefix.trim().toLowerCase(Locale.ROOT);
        String pattern = TagNormalizer.escapeLike(normalizedPrefix) + "%";

        Set<String> merged = new TreeSet<>();
        String taskWhere = currentUser.role() == UserRole.MANAGER
                ? "e.manager.id = :uid and e.creator.id <> e.assignee.id"
                : "e.creator.id = :uid and e.assignee.id = :uid";
        merged.addAll(entityManager.createQuery(
                        "select distinct t from Task e join e.tags t"
                                + " where " + taskWhere + " and t like :pattern escape '\\'"
                                + " order by t asc",
                        String.class)
                .setParameter("uid", currentUser.id())
                .setParameter("pattern", pattern)
                .setMaxResults(SUGGEST_LIMIT)
                .getResultList());

        if (currentUser.role() == UserRole.RECRUIT) {
            merged.addAll(entityManager.createQuery(
                            "select distinct t from Issue e join e.tags t"
                                    + " where e.owner.id = :uid and t like :pattern escape '\\'"
                                    + " order by t asc",
                            String.class)
                    .setParameter("uid", currentUser.id())
                    .setParameter("pattern", pattern)
                    .setMaxResults(SUGGEST_LIMIT)
                    .getResultList());

            merged.addAll(entityManager.createQuery(
                            "select distinct t from AdditionalNote e join e.tags t"
                                    + " where e.owner.id = :uid and t like :pattern escape '\\'"
                                    + " order by t asc",
                            String.class)
                    .setParameter("uid", currentUser.id())
                    .setParameter("pattern", pattern)
                    .setMaxResults(SUGGEST_LIMIT)
                    .getResultList());
        }

        return merged.stream().limit(SUGGEST_LIMIT).toList();
    }
}
