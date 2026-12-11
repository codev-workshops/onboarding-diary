package com.codev.diary.security;

import com.codev.diary.common.ResourceNotFoundException;
import com.codev.diary.users.UserRepository;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Function;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Ownership checks shared by every feature (G17): a recruit sees only their own records, a manager their own and
 * their assigned recruits', an admin everything. Out-of-scope records surface as 404, never 403.
 */
@Service
@Transactional(readOnly = true)
public class AccessScopeService {

    private final UserRepository userRepository;

    public AccessScopeService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    public AccessScope scopeFor(AuthenticatedUser caller) {
        if (caller.isAdmin()) {
            return AccessScope.everything();
        }
        Set<Long> ids = new HashSet<>();
        ids.add(caller.id());
        if (caller.isManager()) {
            ids.addAll(userRepository.findIdsByManagerId(caller.id()));
        }
        return new AccessScope(false, ids);
    }

    /** True when the caller may access records owned by {@code ownerId}. */
    public boolean canAccessUser(AuthenticatedUser caller, Long ownerId) {
        if (caller.isAdmin() || caller.id().equals(ownerId)) {
            return true;
        }
        return caller.isManager() && userRepository.existsByIdAndManagerId(ownerId, caller.id());
    }

    /** Throws {@link ResourceNotFoundException} unless the caller may access records owned by {@code ownerId}. */
    public void requireUserAccess(AuthenticatedUser caller, Long ownerId, String resource, Object id) {
        if (!canAccessUser(caller, ownerId)) {
            throw ResourceNotFoundException.of(resource, id);
        }
    }

    /** Returns {@code record} when it is in the caller's scope, otherwise throws {@link ResourceNotFoundException}. */
    public <T> T requireInScope(
            AuthenticatedUser caller, T record, Function<T, Long> ownerId, String resource, Object id) {
        requireUserAccess(caller, ownerId.apply(record), resource, id);
        return record;
    }
}
