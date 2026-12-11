package com.codev.diary.feedback;

import com.codev.diary.security.AccessScope;
import com.codev.diary.security.AuthenticatedUser;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.jpa.domain.Specification;

/** JPA specifications for scoping and filtering {@link Feedback} queries. */
final class FeedbackSpecifications {

    private FeedbackSpecifications() {}

    static Specification<Feedback> filter(
            AuthenticatedUser caller,
            AccessScope scope,
            FeedbackDirection direction,
            Long recipientId,
            Long authorId) {
        List<Specification<Feedback>> specs = new ArrayList<>();
        if (!scope.all()) {
            specs.add((root, query, cb) ->
                    cb.or(root.get("authorId").in(scope.userIds()), root.get("recipientId").in(scope.userIds())));
        }
        if (caller.isManager()) {
            specs.add((root, query, cb) -> cb.isFalse(root.get("anonymous")));
        }
        if (direction != null) {
            specs.add((root, query, cb) -> cb.equal(root.get("direction"), direction));
        }
        if (recipientId != null) {
            specs.add((root, query, cb) -> cb.equal(root.get("recipientId"), recipientId));
        }
        if (authorId != null) {
            specs.add((root, query, cb) -> cb.equal(root.get("authorId"), authorId));
            specs.add((root, query, cb) ->
                    cb.or(cb.isFalse(root.get("anonymous")), cb.equal(root.get("authorId"), caller.id())));
        }
        return Specification.allOf(specs);
    }

    static Specification<Feedback> anonymousInScope(Long recipientId, Instant fromInclusive, Instant toExclusive) {
        List<Specification<Feedback>> specs = new ArrayList<>();
        specs.add((root, query, cb) -> cb.isTrue(root.get("anonymous")));
        if (recipientId != null) {
            specs.add((root, query, cb) -> cb.equal(root.get("recipientId"), recipientId));
        }
        if (fromInclusive != null) {
            specs.add((root, query, cb) -> cb.greaterThanOrEqualTo(root.get("createdAt"), fromInclusive));
        }
        if (toExclusive != null) {
            specs.add((root, query, cb) -> cb.lessThan(root.get("createdAt"), toExclusive));
        }
        return Specification.allOf(specs);
    }
}
