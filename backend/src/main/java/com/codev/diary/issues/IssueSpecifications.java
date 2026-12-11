package com.codev.diary.issues;

import com.codev.diary.security.AccessScope;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.jpa.domain.Specification;

final class IssueSpecifications {

    private IssueSpecifications() {}

    static Specification<Issue> matching(
            AccessScope scope, IssueStatus status, IssuePriority priority, Long reporterId) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (!scope.all()) {
                predicates.add(root.get("reporterId").in(scope.userIds()));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (priority != null) {
                predicates.add(cb.equal(root.get("priority"), priority));
            }
            if (reporterId != null) {
                predicates.add(cb.equal(root.get("reporterId"), reporterId));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}
