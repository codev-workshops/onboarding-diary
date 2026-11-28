package com.codev.onboardingdiary.security;

import com.codev.onboardingdiary.common.ApiException;
import com.codev.onboardingdiary.feedback.FeedbackNote;
import com.codev.onboardingdiary.user.Role;
import com.codev.onboardingdiary.user.User;
import com.codev.onboardingdiary.user.UserRepository;
import org.springframework.stereotype.Component;

/** Single place for object-level authorization rules (REQUIREMENTS.md §4.4). */
@Component
public class AccessPolicy {

    private static final String NOT_YOUR_RECRUIT = "You do not have access to this recruit's diary";

    private final UserRepository users;

    public AccessPolicy(UserRepository users) {
        this.users = users;
    }

    public boolean canRead(AppUserDetails caller, User recruit) {
        return switch (caller.getRole()) {
            case NEW_RECRUIT -> recruit.getId().equals(caller.getId());
            case MANAGER -> recruit.isRecruit() && recruit.isManagedBy(caller.getId());
            case ADMIN -> true;
        };
    }

    public boolean canWriteEntry(AppUserDetails caller, User owner) {
        return caller.is(Role.NEW_RECRUIT) && owner.getId().equals(caller.getId());
    }

    public boolean canCreateFeedback(AppUserDetails caller, User recruit) {
        return switch (caller.getRole()) {
            case NEW_RECRUIT -> recruit.getId().equals(caller.getId());
            case MANAGER -> recruit.isRecruit() && recruit.isManagedBy(caller.getId());
            case ADMIN -> false;
        };
    }

    public boolean canModifyFeedback(AppUserDetails caller, FeedbackNote note) {
        return note.getAuthor().getId().equals(caller.getId()) && canCreateFeedback(caller, note.getRecruit());
    }

    /** Loads a recruit (404 if missing) and checks read access (403). */
    public User requireReadableRecruit(AppUserDetails caller, Long recruitId) {
        User recruit = users.findById(recruitId)
                .filter(User::isRecruit)
                .orElseThrow(() -> ApiException.notFound("Recruit not found"));
        if (!canRead(caller, recruit)) {
            throw ApiException.forbidden(NOT_YOUR_RECRUIT);
        }
        return recruit;
    }

    /**
     * Resolves the recruit whose diary a list endpoint should show. Recruits default to themselves; managers and
     * admins must name a recruit they may read.
     */
    public User resolveListRecruit(AppUserDetails caller, Long recruitId) {
        if (caller.is(Role.NEW_RECRUIT)) {
            if (recruitId != null && !recruitId.equals(caller.getId())) {
                throw ApiException.forbidden(NOT_YOUR_RECRUIT);
            }
            return users.findById(caller.getId()).orElseThrow(() -> ApiException.notFound("Recruit not found"));
        }
        if (recruitId == null) {
            throw ApiException.invalidField("recruitId", "is required");
        }
        return requireReadableRecruit(caller, recruitId);
    }

    /** The calling recruit's own user record; only recruits create tasks, issues and notes. */
    public User requireOwnRecruit(AppUserDetails caller) {
        if (!caller.is(Role.NEW_RECRUIT)) {
            throw ApiException.forbidden("Only new recruits can create diary entries");
        }
        return users.findById(caller.getId()).orElseThrow(() -> ApiException.notFound("Recruit not found"));
    }

    public void checkRead(AppUserDetails caller, User recruit) {
        if (!canRead(caller, recruit)) {
            throw ApiException.forbidden(NOT_YOUR_RECRUIT);
        }
    }

    public void checkWriteEntry(AppUserDetails caller, User owner) {
        if (!canWriteEntry(caller, owner)) {
            throw ApiException.forbidden("Only the recruit who owns this entry can change it");
        }
    }
}
