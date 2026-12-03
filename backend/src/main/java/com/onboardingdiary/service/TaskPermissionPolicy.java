package com.onboardingdiary.service;

import com.onboardingdiary.domain.Task;
import com.onboardingdiary.domain.User;
import com.onboardingdiary.domain.UserRole;
import com.onboardingdiary.security.AuthenticatedUser;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Per-action task permissions (Architecture Section 20.1). */
@Component
public class TaskPermissionPolicy {

    public boolean canView(AuthenticatedUser user, Task task) {
        return switch (user.role()) {
            case RECRUIT -> is(task.getAssignee(), user.id())
                    && (task.getStatus().isPublished() || is(task.getCreator(), user.id()));
            case MANAGER -> task.getStatus().isPublished() && is(task.getManager(), user.id());
            case ADMIN -> task.getStatus().isPublished();
            case PENDING, EMAIL_VERIFICATION -> false;
        };
    }

    /** The assignee advances the task through its state machine. */
    public boolean canChangeStatus(AuthenticatedUser user, Task task) {
        return isRecruitAssignee(user, task);
    }

    /** Title, description, category, priority and entry date belong to the creator. */
    public boolean canEditDetails(AuthenticatedUser user, Task task) {
        return isRecruitAssignee(user, task) && is(task.getCreator(), user.id());
    }

    public boolean canDelete(AuthenticatedUser user, Task task) {
        return canEditDetails(user, task);
    }

    private static boolean isRecruitAssignee(AuthenticatedUser user, Task task) {
        return user.role() == UserRole.RECRUIT && is(task.getAssignee(), user.id());
    }

    private static boolean is(User user, UUID id) {
        return user != null && user.getId().equals(id);
    }
}
