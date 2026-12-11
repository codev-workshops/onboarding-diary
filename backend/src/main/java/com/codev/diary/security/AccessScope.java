package com.codev.diary.security;

import java.util.Set;

/**
 * Owner ids whose records the caller may see (G17). {@code all} is true for admins, in which case
 * {@code userIds} is empty and must not be used as a filter.
 */
public record AccessScope(boolean all, Set<Long> userIds) {

    public AccessScope {
        userIds = Set.copyOf(userIds);
    }

    public static AccessScope everything() {
        return new AccessScope(true, Set.of());
    }

    public boolean includes(Long userId) {
        return all || userIds.contains(userId);
    }
}
