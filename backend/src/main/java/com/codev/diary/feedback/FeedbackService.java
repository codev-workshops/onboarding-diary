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
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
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

    static final String ANONYMOUS_AUTHOR_NAME = "Anonymous";

    private static final String RESOURCE_FEEDBACK = "Feedback";
    private static final String RESOURCE_RECIPIENT = "Recipient";
    private static final Set<String> SORTABLE_FIELDS =
            Set.of("id", "authorId", "recipientId", "direction", "rating", "createdAt");
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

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
        Specification<Feedback> spec =
                FeedbackSpecifications.filter(caller, scope, direction, recipientId, authorId);
        Page<Feedback> page = feedbackRepository.findAll(spec, pageable);
        Map<Long, String> names = loadUserNames(page, caller);
        return PageResponse.from(page, f -> toDto(f, names, caller));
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
        boolean anonymous = Boolean.TRUE.equals(request.anonymous());
        if (anonymous && caller.isManager()) {
            throw InvalidRequestException.forField("anonymous", "Managers cannot submit anonymous feedback.");
        }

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
        Feedback saved = feedbackRepository.save(new Feedback(
                caller.id(), recipient.getId(), direction, rating, request.body().trim(), anonymous));

        return new FeedbackDto(
                saved.getId(),
                saved.getAuthorId(),
                caller.fullName(),
                saved.getRecipientId(),
                recipient.getFullName(),
                saved.getDirection(),
                saved.getRating() == null ? null : saved.getRating().intValue(),
                saved.getBody(),
                saved.isAnonymous(),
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
        Set<Long> userIds = new HashSet<>();
        if (!isMaskedAuthor(feedback, caller)) {
            userIds.add(feedback.getAuthorId());
        }
        userIds.add(feedback.getRecipientId());
        Map<Long, String> names = loadUserNames(userIds);
        return toDto(feedback, names, caller);
    }

    @Transactional(readOnly = true)
    public AnonymousFeedbackSummaryDto anonymousSummary(AuthenticatedUser caller, LocalDate from, LocalDate to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw InvalidRequestException.forField("from", "'from' date must not be after 'to' date.");
        }

        long cohortSize = caller.isManager()
                ? feedbackRepository.countActiveRecruitsByManagerId(caller.id())
                : feedbackRepository.countAllActiveRecruits();
        if (cohortSize < AnonymousFeedbackSummaryDto.DEFAULT_MIN_COHORT_SIZE) {
            return AnonymousFeedbackSummaryDto.suppressed(cohortSize);
        }

        Long recipientFilter = caller.isManager() ? caller.id() : null;
        Instant fromInclusive = from != null ? from.atStartOfDay(ZoneOffset.UTC).toInstant() : null;
        Instant toExclusive = to != null ? to.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant() : null;

        List<Feedback> entries = feedbackRepository.findAll(
                FeedbackSpecifications.anonymousInScope(recipientFilter, fromInclusive, toExclusive));

        long feedbackCount = entries.size();
        long ratedCount = 0;
        long ratingSum = 0;
        List<String> comments = new ArrayList<>(entries.size());
        for (Feedback entry : entries) {
            comments.add(entry.getBody());
            if (entry.getRating() != null) {
                ratedCount++;
                ratingSum += entry.getRating();
            }
        }
        Double averageRating =
                ratedCount == 0 ? null : Math.round(((double) ratingSum / ratedCount) * 100.0) / 100.0;
        Collections.shuffle(comments, SECURE_RANDOM);

        return new AnonymousFeedbackSummaryDto(
                true,
                AnonymousFeedbackSummaryDto.DEFAULT_MIN_COHORT_SIZE,
                cohortSize,
                feedbackCount,
                ratedCount,
                averageRating,
                comments);
    }

    @Transactional
    public void delete(Long id) {
        Feedback feedback = feedbackRepository
                .findById(id)
                .orElseThrow(() -> ResourceNotFoundException.of(RESOURCE_FEEDBACK, id));
        feedbackRepository.delete(feedback);
    }

    private boolean canView(AuthenticatedUser caller, Feedback feedback) {
        if (feedback.isAnonymous()) {
            if (caller.isManager()) {
                return false;
            }
            return caller.isAdmin() || caller.id().equals(feedback.getAuthorId());
        }
        if (caller.isAdmin() || caller.id().equals(feedback.getAuthorId())) {
            return true;
        }
        return accessScopeService.canAccessUser(caller, feedback.getRecipientId());
    }

    private static boolean isMaskedAuthor(Feedback feedback, AuthenticatedUser caller) {
        return feedback.isAnonymous() && !caller.id().equals(feedback.getAuthorId());
    }

    private Map<Long, String> loadUserNames(Page<Feedback> page, AuthenticatedUser caller) {
        Set<Long> userIds = new HashSet<>();
        for (Feedback f : page.getContent()) {
            if (!isMaskedAuthor(f, caller)) {
                userIds.add(f.getAuthorId());
            }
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

    private static FeedbackDto toDto(Feedback feedback, Map<Long, String> names, AuthenticatedUser caller) {
        boolean masked = isMaskedAuthor(feedback, caller);
        Long authorId = masked ? null : feedback.getAuthorId();
        String authorName = masked ? ANONYMOUS_AUTHOR_NAME : names.getOrDefault(feedback.getAuthorId(), "");
        return new FeedbackDto(
                feedback.getId(),
                authorId,
                authorName,
                feedback.getRecipientId(),
                names.getOrDefault(feedback.getRecipientId(), ""),
                feedback.getDirection(),
                feedback.getRating() == null ? null : feedback.getRating().intValue(),
                feedback.getBody(),
                feedback.isAnonymous(),
                feedback.getCreatedAt());
    }
}
