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

    /** The Recruit links and unlinks issues on their own tasks. */
    public boolean canLink(AuthenticatedUser user, Task task) {
        return isRecruitAssignee(user, task);
    }

    /**
     * Title, description, category, priority and entry date belong to the creator. On a
     * Manager-assigned task the rights follow the recruit's current (stamped) Manager (US-58).
     */
    public boolean canEditDetails(AuthenticatedUser user, Task task) {
        if (isManagerAssigned(task)) {
            return isStampedManager(user, task);
        }
        return isRecruitAssignee(user, task) && is(task.getCreator(), user.id());
    }

    public boolean canDelete(AuthenticatedUser user, Task task) {
        return canEditDetails(user, task);
    }

    public static boolean isManagerAssigned(Task task) {
        return task.getChecklistRun() != null
                || !task.getCreator().getId().equals(task.getAssignee().getId());
    }

    private static boolean isStampedManager(AuthenticatedUser user, Task task) {
        return user.role() == UserRole.MANAGER && is(task.getManager(), user.id());
    }

    private static boolean isRecruitAssignee(AuthenticatedUser user, Task task) {
        return user.role() == UserRole.RECRUIT && is(task.getAssignee(), user.id());
    }

    private static boolean is(User user, UUID id) {
        return user != null && user.getId().equals(id);
    }
}
