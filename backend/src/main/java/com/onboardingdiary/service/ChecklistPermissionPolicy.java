package com.onboardingdiary.service;

import com.onboardingdiary.domain.Checklist;
import com.onboardingdiary.domain.User;
import com.onboardingdiary.domain.UserRole;
import com.onboardingdiary.exception.ForbiddenException;
import com.onboardingdiary.exception.NotFoundException;
import com.onboardingdiary.repository.UserRepository;
import com.onboardingdiary.security.AuthenticatedUser;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Authorization policy for Onboarding Checklists (Section 12.1.4 & 23.8):
 * - Admin: all departments.
 * - Manager: own department only (404 on single-record ID reads/writes outside their department
 *   so existence is not leaked; 403 CHECKLIST_OUT_OF_SCOPE when creating or filtering another dept).
 * - Recruit: 403 CHECKLIST_OUT_OF_SCOPE on all /api/checklists endpoints.
 */
@Component
@RequiredArgsConstructor
public class ChecklistPermissionPolicy {

    private final UserRepository userRepository;

    public UUID requireManagerOrAdminDepartmentScope(AuthenticatedUser currentUser) {
        if (currentUser.role() == UserRole.ADMIN) {
            return null;
        }
        if (currentUser.role() == UserRole.MANAGER) {
            User manager = userRepository.findWithRelationsById(currentUser.id())
                    .orElseThrow(() -> new ForbiddenException("CHECKLIST_OUT_OF_SCOPE",
                            "You do not have access to onboarding checklists."));
            if (manager.getDepartment() == null) {
                throw new ForbiddenException("CHECKLIST_OUT_OF_SCOPE",
                        "You must be assigned to a department to manage checklists.");
            }
            return manager.getDepartment().getId();
        }
        throw new ForbiddenException("CHECKLIST_OUT_OF_SCOPE",
                "Only Managers and Admins can manage onboarding checklists.");
    }

    public void assertCanFilterOrCreateDepartment(AuthenticatedUser currentUser, UUID requestedDepartmentId) {
        UUID managerDeptId = requireManagerOrAdminDepartmentScope(currentUser);
        if (managerDeptId != null && requestedDepartmentId != null && !managerDeptId.equals(requestedDepartmentId)) {
            throw new ForbiddenException("CHECKLIST_OUT_OF_SCOPE",
                    "Managers can only manage checklists in their own department.");
        }
    }

    public void assertCanAccessChecklist(AuthenticatedUser currentUser, Checklist checklist) {
        UUID managerDeptId = requireManagerOrAdminDepartmentScope(currentUser);
        if (managerDeptId != null && !managerDeptId.equals(checklist.getDepartment().getId())) {
            throw new NotFoundException("CHECKLIST_NOT_FOUND", "Checklist not found.");
        }
    }

    public void assertAdminOnly(AuthenticatedUser currentUser) {
        if (currentUser.role() != UserRole.ADMIN) {
            throw new ForbiddenException("CHECKLIST_OUT_OF_SCOPE",
                    "Only Admins can duplicate checklists across departments.");
        }
    }
}
