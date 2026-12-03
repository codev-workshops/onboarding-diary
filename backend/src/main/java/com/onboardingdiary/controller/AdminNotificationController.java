package com.onboardingdiary.controller;

import com.onboardingdiary.dto.AcknowledgeAllResponse;
import com.onboardingdiary.dto.AdminNotificationResponse;
import com.onboardingdiary.dto.PageResponse;
import com.onboardingdiary.security.AuthenticatedUser;
import com.onboardingdiary.service.AdminNotificationService;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/notifications")
@RequiredArgsConstructor
public class AdminNotificationController {

    private final AdminNotificationService notificationService;

    @GetMapping
    public PageResponse<AdminNotificationResponse> list(
            @RequestParam(name = "acknowledged", required = false) Boolean acknowledged,
            Pageable pageable
    ) {
        return notificationService.list(acknowledged, pageable);
    }

    @PostMapping("/{id}/acknowledge")
    public AdminNotificationResponse acknowledge(
            @PathVariable UUID id,
            @AuthenticationPrincipal AuthenticatedUser currentUser
    ) {
        return notificationService.acknowledge(id, currentUser.id());
    }

    @PostMapping("/acknowledge-all")
    public AcknowledgeAllResponse acknowledgeAll(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        return notificationService.acknowledgeAll(currentUser.id());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(
            @PathVariable UUID id,
            @AuthenticationPrincipal AuthenticatedUser currentUser
    ) {
        notificationService.delete(id, currentUser.id());
        return ResponseEntity.noContent().build();
    }
}
