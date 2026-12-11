package com.codev.diary.feedback;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.codev.diary.common.InvalidRequestException;
import com.codev.diary.common.PageResponse;
import com.codev.diary.common.ResourceNotFoundException;
import com.codev.diary.security.AccessScope;
import com.codev.diary.security.AccessScopeService;
import com.codev.diary.security.AuthenticatedUser;
import com.codev.diary.security.Role;
import com.codev.diary.users.User;
import com.codev.diary.users.UserRepository;
import java.lang.reflect.Field;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

class FeedbackServiceTest {

    private FeedbackRepository feedbackRepository;
    private UserRepository userRepository;
    private AccessScopeService accessScopeService;
    private FeedbackService service;

    @BeforeEach
    void setUp() {
        feedbackRepository = mock(FeedbackRepository.class);
        userRepository = mock(UserRepository.class);
        accessScopeService = mock(AccessScopeService.class);
        service = new FeedbackService(feedbackRepository, userRepository, accessScopeService);
    }

    @Test
    void createRejectsSelfFeedback() {
        AuthenticatedUser manager = new AuthenticatedUser(2L, "m@test", "Manager", Role.MANAGER, null);
        CreateFeedbackRequest request = new CreateFeedbackRequest(2L, "Great job", 5);

        assertThatThrownBy(() -> service.create(manager, request))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("yourself");
    }

    @Test
    void createRejectsNonexistentRecipient() {
        AuthenticatedUser manager = new AuthenticatedUser(2L, "m@test", "Manager", Role.MANAGER, null);
        when(userRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.create(manager, new CreateFeedbackRequest(99L, "Good", 4)))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void createManagerToAssignedRecruitDerivesDirectionAndSaves() {
        AuthenticatedUser manager = new AuthenticatedUser(2L, "m@test", "Morgan Manager", Role.MANAGER, null);
        User recruit = user(3L, "r@test", "Riley Recruit", Role.RECRUIT, 2L);
        when(userRepository.findById(3L)).thenReturn(Optional.of(recruit));
        when(feedbackRepository.save(any(Feedback.class))).thenAnswer(inv -> {
            Feedback f = inv.getArgument(0);
            setField(f, "id", 10L);
            f.onCreate();
            return f;
        });

        FeedbackDto dto = service.create(manager, new CreateFeedbackRequest(3L, "  Solid progress  ", 5));

        assertThat(dto.id()).isEqualTo(10L);
        assertThat(dto.authorId()).isEqualTo(2L);
        assertThat(dto.authorName()).isEqualTo("Morgan Manager");
        assertThat(dto.recipientId()).isEqualTo(3L);
        assertThat(dto.recipientName()).isEqualTo("Riley Recruit");
        assertThat(dto.direction()).isEqualTo(FeedbackDirection.MANAGER_TO_RECRUIT);
        assertThat(dto.rating()).isEqualTo(5);
        assertThat(dto.body()).isEqualTo("Solid progress");
        assertThat(dto.createdAt()).isNotNull();
    }

    @Test
    void createManagerRejectsNonRecruitOrOtherManagersRecruit() {
        AuthenticatedUser manager = new AuthenticatedUser(2L, "m@test", "Manager", Role.MANAGER, null);
        User otherManager = user(5L, "m2@test", "Other Manager", Role.MANAGER, null);
        User otherRecruit = user(6L, "r2@test", "Other Recruit", Role.RECRUIT, 5L);
        when(userRepository.findById(5L)).thenReturn(Optional.of(otherManager));
        when(userRepository.findById(6L)).thenReturn(Optional.of(otherRecruit));

        assertThatThrownBy(() -> service.create(manager, new CreateFeedbackRequest(5L, "Hi", null)))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.create(manager, new CreateFeedbackRequest(6L, "Hi", null)))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void createRecruitToAssignedManagerDerivesDirectionWithNullRating() {
        AuthenticatedUser recruit = new AuthenticatedUser(3L, "r@test", "Riley Recruit", Role.RECRUIT, 2L);
        User manager = user(2L, "m@test", "Morgan Manager", Role.MANAGER, null);
        when(userRepository.findById(2L)).thenReturn(Optional.of(manager));
        when(feedbackRepository.save(any(Feedback.class))).thenAnswer(inv -> {
            Feedback f = inv.getArgument(0);
            setField(f, "id", 11L);
            f.onCreate();
            return f;
        });

        FeedbackDto dto = service.create(recruit, new CreateFeedbackRequest(2L, "Very helpful", null));

        assertThat(dto.direction()).isEqualTo(FeedbackDirection.RECRUIT_TO_MANAGER);
        assertThat(dto.rating()).isNull();
    }

    @Test
    void createRecruitRejectsWhenNoAssignedManagerOrWrongManager() {
        AuthenticatedUser unassigned = new AuthenticatedUser(7L, "u@test", "Unassigned", Role.RECRUIT, null);
        AuthenticatedUser assigned = new AuthenticatedUser(3L, "r@test", "Riley", Role.RECRUIT, 2L);
        when(userRepository.findById(2L)).thenReturn(Optional.empty());

        // Unassigned recruit gets 400 regardless of whether recipientId exists (prevents enumeration)
        assertThatThrownBy(() -> service.create(unassigned, new CreateFeedbackRequest(99999L, "Thanks", 4)))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("assigned manager");
        assertThatThrownBy(() -> service.create(assigned, new CreateFeedbackRequest(5L, "Thanks", 4)))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.create(assigned, new CreateFeedbackRequest(2L, "Thanks", 4)))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void createRejectsAdminRole() {
        AuthenticatedUser admin = new AuthenticatedUser(1L, "a@test", "Admin", Role.ADMIN, null);
        User recruit = user(3L, "r@test", "Riley", Role.RECRUIT, 2L);
        when(userRepository.findById(3L)).thenReturn(Optional.of(recruit));

        assertThatThrownBy(() -> service.create(admin, new CreateFeedbackRequest(3L, "Note", 3)))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void getAllowsAuthorRecipientManagerAndAdminAndRejectsOutsider() {
        Feedback feedback = new Feedback(2L, 3L, FeedbackDirection.MANAGER_TO_RECRUIT, (short) 4, "Good");
        setField(feedback, "id", 20L);
        feedback.onCreate();

        when(feedbackRepository.findById(20L)).thenReturn(Optional.of(feedback));
        when(userRepository.findAllById(Set.of(2L, 3L)))
                .thenReturn(List.of(
                        user(2L, "m@test", "Morgan Manager", Role.MANAGER, null),
                        user(3L, "r@test", "Riley Recruit", Role.RECRUIT, 2L)));

        AuthenticatedUser admin = new AuthenticatedUser(1L, "a@test", "Admin", Role.ADMIN, null);
        AuthenticatedUser author = new AuthenticatedUser(2L, "m@test", "Morgan Manager", Role.MANAGER, null);
        AuthenticatedUser recipient = new AuthenticatedUser(3L, "r@test", "Riley Recruit", Role.RECRUIT, 2L);
        AuthenticatedUser outsider = new AuthenticatedUser(9L, "o@test", "Outsider", Role.RECRUIT, null);

        when(accessScopeService.canAccessUser(recipient, 3L)).thenReturn(true);
        when(accessScopeService.canAccessUser(outsider, 3L)).thenReturn(false);

        assertThat(service.get(admin, 20L).id()).isEqualTo(20L);
        assertThat(service.get(author, 20L).id()).isEqualTo(20L);
        assertThat(service.get(recipient, 20L).id()).isEqualTo(20L);

        assertThatThrownBy(() -> service.get(outsider, 20L)).isInstanceOf(ResourceNotFoundException.class);
        when(feedbackRepository.findById(999L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.get(admin, 999L)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @SuppressWarnings("unchecked")
    void listHandlesEmptyAndNonEmptyPages() {
        AuthenticatedUser admin = new AuthenticatedUser(1L, "a@test", "Admin", Role.ADMIN, null);
        when(accessScopeService.scopeFor(admin)).thenReturn(AccessScope.everything());
        when(feedbackRepository.findAll(any(Specification.class), any(PageRequest.class)))
                .thenReturn(Page.empty(PageRequest.of(0, 20)));

        PageResponse<FeedbackDto> empty = service.list(admin, null, null, null, PageRequest.of(0, 20));
        assertThat(empty.items()).isEmpty();

        Feedback f = new Feedback(2L, 3L, FeedbackDirection.MANAGER_TO_RECRUIT, null, "Keep it up");
        setField(f, "id", 30L);
        f.onCreate();
        when(feedbackRepository.findAll(any(Specification.class), any(PageRequest.class)))
                .thenReturn(new PageImpl<>(List.of(f), PageRequest.of(0, 20), 1));
        when(userRepository.findAllById(Set.of(2L, 3L)))
                .thenReturn(List.of(user(2L, "m@test", "Morgan", Role.MANAGER, null)));

        PageResponse<FeedbackDto> populated = service.list(
                admin, FeedbackDirection.MANAGER_TO_RECRUIT, 3L, 2L, PageRequest.of(0, 20, Sort.by("createdAt")));
        assertThat(populated.items()).hasSize(1);
        assertThat(populated.items().getFirst().rating()).isNull();
        assertThat(populated.items().getFirst().authorName()).isEqualTo("Morgan");
        assertThat(populated.items().getFirst().recipientName()).isEmpty();

        assertThatThrownBy(() -> service.list(admin, null, null, null, PageRequest.of(0, 20, Sort.by("authorName"))))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("authorName");
    }

    @Test
    void deleteRemovesExistingAndThrowsForMissing() {
        Feedback feedback = new Feedback(2L, 3L, FeedbackDirection.MANAGER_TO_RECRUIT, (short) 5, "Nice");
        when(feedbackRepository.findById(40L)).thenReturn(Optional.of(feedback));
        service.delete(40L);
        verify(feedbackRepository).delete(feedback);

        when(feedbackRepository.findById(41L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.delete(41L)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void createRejectsAnonymousFromManagerAndAllowsRecruit() {
        AuthenticatedUser manager = new AuthenticatedUser(2L, "m@test", "Morgan Manager", Role.MANAGER, null);
        assertThatThrownBy(() -> service.create(manager, new CreateFeedbackRequest(3L, "Secret", 4, true)))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("anonymous");

        AuthenticatedUser recruit = new AuthenticatedUser(3L, "r@test", "Riley Recruit", Role.RECRUIT, 2L);
        User mgr = user(2L, "m@test", "Morgan Manager", Role.MANAGER, null);
        when(userRepository.findById(2L)).thenReturn(Optional.of(mgr));
        when(feedbackRepository.save(any(Feedback.class))).thenAnswer(inv -> {
            Feedback f = inv.getArgument(0);
            setField(f, "id", 50L);
            f.onCreate();
            return f;
        });

        FeedbackDto dto = service.create(recruit, new CreateFeedbackRequest(2L, "  Honest feedback  ", 4, true));
        assertThat(dto.anonymous()).isTrue();
        assertThat(dto.authorId()).isEqualTo(3L);
        assertThat(dto.authorName()).isEqualTo("Riley Recruit");
        assertThat(dto.direction()).isEqualTo(FeedbackDirection.RECRUIT_TO_MANAGER);
    }

    @Test
    void getAnonymousHidesFromManagerMasksForAdminAndShowsToAuthor() {
        Feedback anon = new Feedback(3L, 2L, FeedbackDirection.RECRUIT_TO_MANAGER, (short) 4, "Candid note", true);
        setField(anon, "id", 60L);
        anon.onCreate();
        when(feedbackRepository.findById(60L)).thenReturn(Optional.of(anon));
        when(userRepository.findAllById(Set.of(2L)))
                .thenReturn(List.of(user(2L, "m@test", "Morgan Manager", Role.MANAGER, null)));
        when(userRepository.findAllById(Set.of(2L, 3L)))
                .thenReturn(List.of(
                        user(2L, "m@test", "Morgan Manager", Role.MANAGER, null),
                        user(3L, "r@test", "Riley Recruit", Role.RECRUIT, 2L)));

        AuthenticatedUser admin = new AuthenticatedUser(1L, "a@test", "Admin", Role.ADMIN, null);
        AuthenticatedUser manager = new AuthenticatedUser(2L, "m@test", "Morgan Manager", Role.MANAGER, null);
        AuthenticatedUser author = new AuthenticatedUser(3L, "r@test", "Riley Recruit", Role.RECRUIT, 2L);
        AuthenticatedUser otherRecruit = new AuthenticatedUser(9L, "o@test", "Other", Role.RECRUIT, 2L);

        assertThatThrownBy(() -> service.get(manager, 60L)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.get(otherRecruit, 60L)).isInstanceOf(ResourceNotFoundException.class);

        FeedbackDto adminView = service.get(admin, 60L);
        assertThat(adminView.anonymous()).isTrue();
        assertThat(adminView.authorId()).isNull();
        assertThat(adminView.authorName()).isEqualTo("Anonymous");

        FeedbackDto authorView = service.get(author, 60L);
        assertThat(authorView.anonymous()).isTrue();
        assertThat(authorView.authorId()).isEqualTo(3L);
        assertThat(authorView.authorName()).isEqualTo("Riley Recruit");
    }

    @Test
    @SuppressWarnings("unchecked")
    void anonymousSummaryEnforcesDateValidationCohortThresholdAndAggregation() {
        AuthenticatedUser manager = new AuthenticatedUser(2L, "m@test", "Morgan", Role.MANAGER, null);
        AuthenticatedUser admin = new AuthenticatedUser(1L, "a@test", "Admin", Role.ADMIN, null);

        assertThatThrownBy(() -> service.anonymousSummary(
                        manager, LocalDate.of(2026, 6, 10), LocalDate.of(2026, 6, 1)))
                .isInstanceOf(InvalidRequestException.class);

        when(feedbackRepository.countActiveRecruitsByManagerId(2L)).thenReturn(2L);
        AnonymousFeedbackSummaryDto suppressed = service.anonymousSummary(manager, null, null);
        assertThat(suppressed.eligible()).isFalse();
        assertThat(suppressed.minCohortSize()).isEqualTo(3);
        assertThat(suppressed.cohortSize()).isEqualTo(2L);
        assertThat(suppressed.feedbackCount()).isNull();
        assertThat(suppressed.ratedFeedbackCount()).isNull();
        assertThat(suppressed.averageRating()).isNull();
        assertThat(suppressed.comments()).isEmpty();

        when(feedbackRepository.countActiveRecruitsByManagerId(2L)).thenReturn(3L);
        Feedback a1 = new Feedback(3L, 2L, FeedbackDirection.RECRUIT_TO_MANAGER, (short) 5, "Great support", true);
        Feedback a2 = new Feedback(4L, 2L, FeedbackDirection.RECRUIT_TO_MANAGER, (short) 4, "More pairing", true);
        Feedback a3 = new Feedback(5L, 2L, FeedbackDirection.RECRUIT_TO_MANAGER, null, "Unrated note", true);
        when(feedbackRepository.findAll(any(Specification.class))).thenReturn(List.of(a1, a2, a3));

        AnonymousFeedbackSummaryDto eligible =
                service.anonymousSummary(manager, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31));
        assertThat(eligible.eligible()).isTrue();
        assertThat(eligible.minCohortSize()).isEqualTo(3);
        assertThat(eligible.cohortSize()).isEqualTo(3L);
        assertThat(eligible.feedbackCount()).isEqualTo(3L);
        assertThat(eligible.ratedFeedbackCount()).isEqualTo(2L);
        assertThat(eligible.averageRating()).isEqualTo(4.5);
        assertThat(eligible.comments()).containsExactlyInAnyOrder("Great support", "More pairing", "Unrated note");

        when(feedbackRepository.countAllActiveRecruits()).thenReturn(4L);
        when(feedbackRepository.findAll(any(Specification.class))).thenReturn(List.of(a3));
        AnonymousFeedbackSummaryDto adminSummary = service.anonymousSummary(admin, null, null);
        assertThat(adminSummary.eligible()).isTrue();
        assertThat(adminSummary.feedbackCount()).isEqualTo(1L);
        assertThat(adminSummary.ratedFeedbackCount()).isZero();
        assertThat(adminSummary.averageRating()).isNull();
        assertThat(adminSummary.comments()).containsExactly("Unrated note");
    }

    @Test
    void feedbackToStringDoesNotLeakAuthorOrBody() {
        Feedback anon = new Feedback(77777L, 2L, FeedbackDirection.RECRUIT_TO_MANAGER, (short) 4, "SUPER_SECRET_BODY", true);
        String repr = anon.toString();
        assertThat(repr).doesNotContain("77777").doesNotContain("SUPER_SECRET_BODY");
    }

    private static User user(Long id, String email, String fullName, Role role, Long managerId) {
        User u = new User(email, "hash", fullName, role);
        u.setManagerId(managerId);
        setField(u, "id", id);
        return u;
    }

    private static void setField(Object target, String name, Object value) {
        try {
            Field f = target.getClass().getDeclaredField(name);
            f.setAccessible(true);
            f.set(target, value);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException(e);
        }
    }
}
