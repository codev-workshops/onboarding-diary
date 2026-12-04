package com.onboardingdiary.service;

import com.onboardingdiary.domain.AccountStatus;
import com.onboardingdiary.domain.User;
import com.onboardingdiary.domain.UserRole;
import com.onboardingdiary.dto.RecruitOptionResponse;
import com.onboardingdiary.exception.ForbiddenException;
import com.onboardingdiary.repository.AdditionalNoteRepository;
import com.onboardingdiary.repository.FeedbackRepository;
import com.onboardingdiary.repository.IssueRepository;
import com.onboardingdiary.repository.TaskRepository;
import com.onboardingdiary.repository.UserRepository;
import com.onboardingdiary.security.AuthenticatedUser;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class RecruitLookupService {

    private final UserRepository userRepository;
    private final TaskRepository taskRepository;
    private final IssueRepository issueRepository;
    private final FeedbackRepository feedbackRepository;
    private final AdditionalNoteRepository additionalNoteRepository;

    @Transactional(readOnly = true)
    public List<RecruitOptionResponse> searchRecruits(
            AuthenticatedUser currentUser,
            String query,
            UUID departmentId
    ) {
        return searchRecruits(currentUser, query, departmentId, false);
    }

    @Transactional(readOnly = true)
    public List<RecruitOptionResponse> searchRecruits(
            AuthenticatedUser currentUser,
            String query,
            UUID departmentId,
            boolean assignable
    ) {
        return searchRecruits(currentUser, query, departmentId, assignable, false);
    }

    /**
     * {@code assignable}: only active recruits currently assigned to the calling Manager (US-58).
     * {@code currentOnly}: all recruits currently assigned to the calling Manager regardless of account status
     * (excluding former reports with history), matching management report scoping.
     */
    @Transactional(readOnly = true)
    public List<RecruitOptionResponse> searchRecruits(
            AuthenticatedUser currentUser,
            String query,
            UUID departmentId,
            boolean assignable,
            boolean currentOnly
    ) {
        Set<UUID> historicalRecruitIds = new HashSet<>();
        if (currentUser.role() == UserRole.MANAGER && !assignable && !currentOnly) {
            historicalRecruitIds.addAll(taskRepository.findDistinctAssigneeIdsByManagerId(currentUser.id()));
            historicalRecruitIds.addAll(issueRepository.findDistinctOwnerIdsByManagerId(currentUser.id()));
            historicalRecruitIds.addAll(feedbackRepository.findDistinctOwnerIdsByManagerId(currentUser.id()));
            historicalRecruitIds.addAll(additionalNoteRepository.findDistinctOwnerIdsByManagerId(currentUser.id()));
        }

        Specification<User> spec = (root, cq, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("role"), UserRole.RECRUIT));

            if (departmentId != null) {
                predicates.add(cb.equal(root.get("department").get("id"), departmentId));
            }
            if (assignable) {
                predicates.add(cb.equal(root.get("accountStatus"), AccountStatus.ACTIVE));
                predicates.add(cb.equal(root.get("manager").get("id"), currentUser.id()));
            }

            if (query != null && !query.isBlank()) {
                String pattern = "%" + query.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("name")), pattern),
                        cb.like(cb.lower(root.get("email")), pattern)
                ));
            }

            if (currentUser.role() == UserRole.MANAGER) {
                Predicate assignedToMe = cb.equal(root.get("manager").get("id"), currentUser.id());
                if (historicalRecruitIds.isEmpty()) {
                    predicates.add(assignedToMe);
                } else {
                    predicates.add(cb.or(assignedToMe, root.get("id").in(historicalRecruitIds)));
                }
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };

        return userRepository.findAll(spec, Sort.by(Sort.Direction.ASC, "name"))
                .stream()
                .map(u -> new RecruitOptionResponse(
                        u.getId(),
                        u.getName(),
                        u.getEmail(),
                        u.getDepartment() != null ? u.getDepartment().getId() : null,
                        u.getDepartment() != null ? u.getDepartment().getName() : null
                ))
                .toList();
    }

    @Transactional(readOnly = true)
    public void assertRecruitInScope(AuthenticatedUser currentUser, UUID recruitId, String message) {
        if (recruitId == null || currentUser.role() != UserRole.MANAGER) {
            return;
        }
        boolean allowed = searchRecruits(currentUser, null, null).stream()
                .anyMatch(r -> r.id().equals(recruitId));
        if (!allowed) {
            throw new ForbiddenException("RECRUIT_NOT_IN_SCOPE", message);
        }
    }
}
