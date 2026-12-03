package com.onboardingdiary.service;

import com.onboardingdiary.config.BusinessTime;
import com.onboardingdiary.domain.AdminNotification;
import com.onboardingdiary.domain.AdminNotificationType;
import com.onboardingdiary.domain.User;
import com.onboardingdiary.dto.AcknowledgeAllResponse;
import com.onboardingdiary.dto.AdminNotificationResponse;
import com.onboardingdiary.dto.PageResponse;
import com.onboardingdiary.dto.PaginationUtils;
import com.onboardingdiary.exception.NotFoundException;
import com.onboardingdiary.repository.AdminNotificationRepository;
import com.onboardingdiary.repository.UserRepository;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Slf4j
@Service
@RequiredArgsConstructor
public class AdminNotificationService {

    private static final Set<String> SORT_FIELDS = Set.of("createdAt");
    private static final Sort DEFAULT_SORT = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

    private final AdminNotificationRepository notificationRepository;
    private final UserRepository userRepository;
    private final BusinessTime businessTime;
    private final PlatformTransactionManager transactionManager;

    /**
     * Commits in its own transaction (ADR-18, {@code REQUIRES_NEW}), so the record survives a rollback of the
     * caller. Programmatic so that it also applies to calls from inside this class.
     */
    public void record(AdminNotificationType type, String description) {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        tx.executeWithoutResult(status -> {
            AdminNotification notification = new AdminNotification();
            notification.setType(type);
            notification.setDescription(truncate(description));
            notification.setCreatedAt(businessTime.now());
            AdminNotification saved = notificationRepository.save(notification);
            log.info("Recorded admin notification type={} id={}", type, saved.getId());
        });
    }

    /** Never throws: a failure to record must not mask the original delivery problem. */
    public void recordSafely(AdminNotificationType type, String description) {
        try {
            record(type, description);
        } catch (RuntimeException ex) {
            log.error("Could not record admin notification type={}: {}", type, ex.getClass().getSimpleName());
        }
    }

    @Transactional(readOnly = true)
    public PageResponse<AdminNotificationResponse> list(Boolean acknowledged, Pageable pageable) {
        Pageable page = PaginationUtils.sanitize(pageable, SORT_FIELDS, DEFAULT_SORT);
        if (page.getSort().getOrderFor("id") == null) {
            page = PageRequest.of(
                    page.getPageNumber(), page.getPageSize(), page.getSort().and(Sort.by(Sort.Order.desc("id"))));
        }
        Page<AdminNotification> result;
        if (acknowledged == null) {
            result = notificationRepository.findAllWithAcknowledger(page);
        } else if (acknowledged) {
            result = notificationRepository.findAcknowledged(page);
        } else {
            result = notificationRepository.findUnacknowledged(page);
        }
        return PageResponse.from(result.map(AdminNotificationResponse::from));
    }

    @Transactional(readOnly = true)
    public long countUnacknowledged() {
        return notificationRepository.countByAcknowledgedAtIsNull();
    }

    /** Idempotent: acknowledging an already acknowledged notification keeps the first who/when. */
    @Transactional(rollbackFor = Exception.class)
    public AdminNotificationResponse acknowledge(UUID id, UUID adminId) {
        if (!notificationRepository.existsById(id)) {
            throw notFound();
        }
        notificationRepository.acknowledge(id, admin(adminId), businessTime.now());
        AdminNotification notification = notificationRepository.findById(id).orElseThrow(this::notFound);
        return AdminNotificationResponse.from(notification);
    }

    @Transactional(rollbackFor = Exception.class)
    public AcknowledgeAllResponse acknowledgeAll(UUID adminId) {
        int count = notificationRepository.acknowledgeAll(admin(adminId), businessTime.now());
        log.info("Admin {} acknowledged {} notification(s)", adminId, count);
        return new AcknowledgeAllResponse(count);
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(UUID id, UUID adminId) {
        AdminNotification notification = notificationRepository.findById(id).orElseThrow(this::notFound);
        notificationRepository.delete(notification);
        log.info("Admin {} deleted notification {}", adminId, id);
    }

    private User admin(UUID adminId) {
        return userRepository.getReferenceById(adminId);
    }

    private NotFoundException notFound() {
        return new NotFoundException("NOTIFICATION_NOT_FOUND", "Notification not found.");
    }

    static String truncate(String description) {
        String text = description == null || description.isBlank() ? "(no details)" : description.strip();
        int max = AdminNotification.MAX_DESCRIPTION_LENGTH;
        return text.length() <= max ? text : text.substring(0, max - 1) + "…";
    }
}
