package com.codev.onboardingdiary.search;

import com.codev.onboardingdiary.security.AccessPolicy;
import com.codev.onboardingdiary.security.AppUserDetails;
import com.codev.onboardingdiary.user.Role;
import com.codev.onboardingdiary.user.User;
import com.codev.onboardingdiary.user.UserRepository;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Resolves which recruits' entries a cross-recruit query may touch, using the same rules as {@link AccessPolicy}:
 * recruits see themselves, managers their assigned recruits, admins everyone (or one named recruit).
 */
@Component
public class RecruitScope {

    /** {@code recruitIds == null} means "all recruits" (admins only). */
    public record Scope(List<Long> recruitIds) {

        public boolean isEmpty() {
            return recruitIds != null && recruitIds.isEmpty();
        }

        public boolean isAll() {
            return recruitIds == null;
        }
    }

    private final AccessPolicy policy;
    private final UserRepository users;

    public RecruitScope(AccessPolicy policy, UserRepository users) {
        this.policy = policy;
        this.users = users;
    }

    public Scope resolve(AppUserDetails caller, Long recruitId) {
        if (caller.is(Role.NEW_RECRUIT)) {
            return new Scope(List.of(policy.resolveListRecruit(caller, recruitId).getId()));
        }
        if (recruitId != null) {
            return new Scope(List.of(policy.requireReadableRecruit(caller, recruitId).getId()));
        }
        if (caller.is(Role.MANAGER)) {
            return new Scope(users.findByManager_IdOrderByFullNameAsc(caller.getId()).stream()
                    .filter(User::isRecruit).map(User::getId).toList());
        }
        return new Scope(null);
    }

    public Map<Long, String> names(Scope scope) {
        List<User> list = scope.isAll() ? users.findAll() : users.findAllById(scope.recruitIds());
        return list.stream().collect(Collectors.toMap(User::getId, User::getFullName, (a, b) -> a));
    }

    public int recruitCount(Scope scope) {
        return scope.isAll() ? (int) users.countByRole(Role.NEW_RECRUIT) : scope.recruitIds().size();
    }

    static Function<Scope, String> clause(String column) {
        return s -> s.isAll() ? "" : " AND " + column + " IN (:recruitIds)";
    }
}
