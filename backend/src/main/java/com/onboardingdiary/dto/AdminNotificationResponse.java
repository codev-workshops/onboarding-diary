package com.onboardingdiary.dto;

import com.onboardingdiary.domain.AdminNotification;
import com.onboardingdiary.domain.AdminNotificationType;
import com.onboardingdiary.domain.User;
import java.time.Instant;
import java.util.UUID;

public record AdminNotificationResponse(
        UUID id,
        AdminNotificationType type,
        String description,
        Instant createdAt,
        Instant acknowledgedAt,
        UUID acknowledgedById,
        String acknowledgedByName
) {
    public static AdminNotificationResponse from(AdminNotification n) {
        User by = n.getAcknowledgedBy();
        return new AdminNotificationResponse(
                n.getId(),
                n.getType(),
                n.getDescription(),
                n.getCreatedAt(),
                n.getAcknowledgedAt(),
                by == null ? null : by.getId(),
                by == null ? null : by.getName()
        );
    }
}
