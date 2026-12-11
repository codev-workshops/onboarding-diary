package com.codev.diary.feedback;

import com.codev.diary.common.InvalidRequestException;
import com.codev.diary.common.PageResponse;
import com.codev.diary.common.ResourceNotFoundException;
import com.codev.diary.security.AccessScope;
import com.codev.diary.security.AccessScopeService;
import com.codev.diary.security.AuthenticatedUser;
import com.codev.diary.security.Role;
import com.codev.diary.users.User;
import com.codev.diary.users.UserRepository;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Business logic and row-level scoping for immutable manager-recruit feedback (G8, G17). */
@Service
public class FeedbackService {

    private static final String RESOURCE_FEEDBACK = "Feedback";
    private static final String RESOURCE_RECIPIENT = "Recipient";
    private static final Set<String> SORTABLE_FIELDS =
            Set.of("id", "authorId", "recipientId", "direction", "rating", "createdAt");

    private final FeedbackRepository feedbackRepository;
    private final UserRepository userRepository;
    private final AccessScopeService accessScopeService;

    public FeedbackService(
            FeedbackRepository feedbackRepository,
            UserRepository userRepository,
            AccessScopeService accessScopeService) {
        this.feedbackRepository = feedbackRepository;
        this.userRepository = userRepository;
        this.accessScopeService = accessScopeService;
    }

    @Transactional(readOnly = true)
    public PageResponse<FeedbackDto> list(
            AuthenticatedUser caller,
            FeedbackDirection direction,
            Long recipientId,
            Long authorId,
            Pageable pageable) {
        validateSort(pageable.getSort());
        AccessScope scope = accessScopeService.scopeFor(caller);
        Specification<Feedback> spec = FeedbackSpecifications.filter(scope, direction, recipientId, authorId);
        Page<Feedback> page = feedbackRepository.findAll(spec, pageable);
        Map<Long, String> names = loadUserNames(page);
        return PageResponse.from(page, f -> toDto(f, names));
    }

    private static void validateSort(Sort sort) {
        for (Sort.Order order : sort) {
            if (!SORTABLE_FIELDS.contains(order.getProperty())) {
                throw InvalidRequestException.forField(
                        "sort", "Unsupported sort field: " + order.getProperty());
            }
        }
    }

    @Transactional
    public FeedbackDto create(AuthenticatedUser caller, CreateFeedbackRequest request) {
        Long recipientId = request.recipientId();
        if (caller.id().equals(recipientId)) {
            throw InvalidRequestException.forField("recipientId", "Cannot give feedback to yourself.");
        }

        FeedbackDirection direction;
        User recipient;
        if (caller.isManager()) {
            recipient = userRepository
                    .findById(recipientId)
                    .orElseThrow(() -> ResourceNotFoundException.of(RESOURCE_RECIPIENT, recipientId));
            if (recipient.getRole() != Role.RECRUIT || !caller.id().equals(recipient.getManagerId())) {
                throw ResourceNotFoundException.of(RESOURCE_RECIPIENT, recipientId);
            }
            direction = FeedbackDirection.MANAGER_TO_RECRUIT;
        } else if (caller.isRecruit()) {
            if (caller.managerId() == null) {
                throw InvalidRequestException.forField("recipientId", "You do not have an assigned manager.");
            }
            if (!caller.managerId().equals(recipientId)) {
                throw ResourceNotFoundException.of(RESOURCE_RECIPIENT, recipientId);
            }
            recipient = userRepository
                    .findById(recipientId)
                    .orElseThrow(() -> ResourceNotFoundException.of(RESOURCE_RECIPIENT, recipientId));
            direction = FeedbackDirection.RECRUIT_TO_MANAGER;
        } else {
            throw new InvalidRequestException("Only managers and recruits can create feedback.");
        }

        Short rating = request.rating() == null ? null : request.rating().shortValue();
        Feedback saved = feedbackRepository.save(
                new Feedback(caller.id(), recipient.getId(), direction, rating, request.body().trim()));

        return new FeedbackDto(
                saved.getId(),
                saved.getAuthorId(),
                caller.fullName(),
                saved.getRecipientId(),
                recipient.getFullName(),
                saved.getDirection(),
                saved.getRating() == null ? null : saved.getRating().intValue(),
                saved.getBody(),
                saved.getCreatedAt());
    }

    @Transactional(readOnly = true)
    public FeedbackDto get(AuthenticatedUser caller, Long id) {
        Feedback feedback = feedbackRepository
                .findById(id)
                .orElseThrow(() -> ResourceNotFoundException.of(RESOURCE_FEEDBACK, id));
        if (!canView(caller, feedback)) {
            throw ResourceNotFoundException.of(RESOURCE_FEEDBACK, id);
        }
        Map<Long, String> names = loadUserNames(Set.of(feedback.getAuthorId(), feedback.getRecipientId()));
        return toDto(feedback, names);
    }

    @Transactional
    public void delete(Long id) {
        Feedback feedback = feedbackRepository
                .findById(id)
                .orElseThrow(() -> ResourceNotFoundException.of(RESOURCE_FEEDBACK, id));
        feedbackRepository.delete(feedback);
    }

    private boolean canView(AuthenticatedUser caller, Feedback feedback) {
        if (caller.isAdmin() || caller.id().equals(feedback.getAuthorId())) {
            return true;
        }
        return accessScopeService.canAccessUser(caller, feedback.getRecipientId());
    }

    private Map<Long, String> loadUserNames(Page<Feedback> page) {
        Set<Long> userIds = new HashSet<>();
        for (Feedback f : page.getContent()) {
            userIds.add(f.getAuthorId());
            userIds.add(f.getRecipientId());
        }
        return loadUserNames(userIds);
    }

    private Map<Long, String> loadUserNames(Set<Long> userIds) {
        if (userIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> names = new HashMap<>();
        for (User user : userRepository.findAllById(userIds)) {
            names.put(user.getId(), user.getFullName());
        }
        return names;
    }

    private static FeedbackDto toDto(Feedback feedback, Map<Long, String> names) {
        return new FeedbackDto(
                feedback.getId(),
                feedback.getAuthorId(),
                names.getOrDefault(feedback.getAuthorId(), ""),
                feedback.getRecipientId(),
                names.getOrDefault(feedback.getRecipientId(), ""),
                feedback.getDirection(),
                feedback.getRating() == null ? null : feedback.getRating().intValue(),
                feedback.getBody(),
                feedback.getCreatedAt());
    }
}
