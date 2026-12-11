package com.codev.diary.tasks;

import com.codev.diary.security.AccessScope;
import jakarta.persistence.criteria.Predicate;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.jpa.domain.Specification;

/** JPA Criteria predicates for scoped and filtered task queries. */
final class TaskSpecifications {

    private TaskSpecifications() {}

    static Specification<Task> matching(
            AccessScope scope,
            Long recruitId,
            TaskStatus status,
            TaskCategory category,
            LocalDate dueBefore,
            Boolean overdue,
            LocalDate today) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (!scope.all()) {
                predicates.add(root.get("recruitId").in(scope.userIds()));
            }
            if (recruitId != null) {
                predicates.add(cb.equal(root.get("recruitId"), recruitId));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (category != null) {
                predicates.add(cb.equal(root.get("category"), category));
            }
            if (dueBefore != null) {
                predicates.add(cb.lessThan(root.get("dueDate"), dueBefore));
            }
            if (overdue != null) {
                if (overdue) {
                    predicates.add(cb.lessThan(root.get("dueDate"), today));
                    predicates.add(cb.notEqual(root.get("status"), TaskStatus.DONE));
                } else {
                    predicates.add(cb.or(
                            cb.isNull(root.get("dueDate")),
                            cb.greaterThanOrEqualTo(root.get("dueDate"), today),
                            cb.equal(root.get("status"), TaskStatus.DONE)));
                }
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}
