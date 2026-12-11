package com.codev.diary.feedback;

import com.codev.diary.security.AccessScope;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.jpa.domain.Specification;

/** JPA specifications for scoping and filtering {@link Feedback} queries. */
final class FeedbackSpecifications {

    private FeedbackSpecifications() {}

    static Specification<Feedback> filter(
            AccessScope scope, FeedbackDirection direction, Long recipientId, Long authorId) {
        List<Specification<Feedback>> specs = new ArrayList<>();
        if (!scope.all()) {
            specs.add((root, query, cb) ->
                    cb.or(root.get("authorId").in(scope.userIds()), root.get("recipientId").in(scope.userIds())));
        }
        if (direction != null) {
            specs.add((root, query, cb) -> cb.equal(root.get("direction"), direction));
        }
        if (recipientId != null) {
            specs.add((root, query, cb) -> cb.equal(root.get("recipientId"), recipientId));
        }
        if (authorId != null) {
            specs.add((root, query, cb) -> cb.equal(root.get("authorId"), authorId));
        }
        return Specification.allOf(specs);
    }
}
