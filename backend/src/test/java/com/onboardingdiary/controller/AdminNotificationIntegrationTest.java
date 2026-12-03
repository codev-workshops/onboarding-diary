package com.onboardingdiary.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.onboardingdiary.domain.AccountStatus;
import com.onboardingdiary.domain.AdminNotification;
import com.onboardingdiary.domain.AdminNotificationType;
import com.onboardingdiary.domain.User;
import com.onboardingdiary.domain.UserRole;
import com.onboardingdiary.repository.AuditEventRepository;
import com.onboardingdiary.repository.AdminNotificationRepository;
import com.onboardingdiary.repository.UserRepository;
import com.onboardingdiary.service.AdminNotificationService;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminNotificationIntegrationTest {

    private static final String ADMIN_EMAIL = "admin@onboardingdiary.local";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AdminNotificationRepository notificationRepository;

    @Autowired
    private AuditEventRepository auditEventRepository;

    @Autowired
    private AdminNotificationService notificationService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @BeforeEach
    void setUp() {
        auditEventRepository.deleteAll();
        notificationRepository.deleteAll();
    }

    @Test
    void listsNewestFirstWithAcknowledgedFilterAndPagination() throws Exception {
        String admin = login(ADMIN_EMAIL, "Admin123!");
        AdminNotification oldest = saved(AdminNotificationType.EMAIL_DELIVERY_FAILURE, "first", Instant.parse("2026-01-01T10:00:00Z"));
        AdminNotification middle = saved(AdminNotificationType.SMTP_CONNECTIVITY_FAILURE, "second", Instant.parse("2026-01-02T10:00:00Z"));
        AdminNotification newest = saved(AdminNotificationType.EMAIL_DELIVERY_FAILURE, "third", Instant.parse("2026-01-03T10:00:00Z"));

        mockMvc.perform(get("/api/admin/notifications").header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.content[0].id").value(newest.getId().toString()))
                .andExpect(jsonPath("$.content[0].type").value("EMAIL_DELIVERY_FAILURE"))
                .andExpect(jsonPath("$.content[0].description").value("third"))
                .andExpect(jsonPath("$.content[0].acknowledgedAt").doesNotExist())
                .andExpect(jsonPath("$.content[2].id").value(oldest.getId().toString()));

        mockMvc.perform(get("/api/admin/notifications?size=2&page=1").header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content[0].id").value(oldest.getId().toString()));

        acknowledge(admin, middle.getId());

        mockMvc.perform(get("/api/admin/notifications?acknowledged=false").header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].id").value(newest.getId().toString()));
        mockMvc.perform(get("/api/admin/notifications?acknowledged=true").header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(middle.getId().toString()));

        mockMvc.perform(get("/api/admin/notifications?sort=description,asc").header("Authorization", bearer(admin)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_SORT_FIELD"));
        mockMvc.perform(get("/api/admin/notifications?acknowledged=maybe").header("Authorization", bearer(admin)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void acknowledgeRecordsWhoAndWhenOnceAndKeepsNotification() throws Exception {
        String admin = login(ADMIN_EMAIL, "Admin123!");
        User secondAdmin = user("second.admin@example.com", UserRole.ADMIN);
        String second = login(secondAdmin.getEmail(), "Password123!");
        AdminNotification n = saved(AdminNotificationType.EMAIL_DELIVERY_FAILURE, "failed", Instant.parse("2026-01-01T10:00:00Z"));
        assertThat(notificationService.countUnacknowledged()).isEqualTo(1);

        mockMvc.perform(post("/api/admin/notifications/{id}/acknowledge", n.getId()).header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.acknowledgedAt").isNotEmpty())
                .andExpect(jsonPath("$.acknowledgedByName").value("System Admin"));

        AdminNotification afterFirst = notificationRepository.findById(n.getId()).orElseThrow();
        Instant firstAckAt = afterFirst.getAcknowledgedAt();

        // A second Admin acknowledging again is a no-op: the first acknowledgment is kept (shared by all Admins).
        mockMvc.perform(post("/api/admin/notifications/{id}/acknowledge", n.getId()).header("Authorization", bearer(second)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.acknowledgedByName").value("System Admin"));
        assertThat(notificationRepository.findById(n.getId()).orElseThrow().getAcknowledgedAt()).isEqualTo(firstAckAt);
        assertThat(notificationService.countUnacknowledged()).isZero();
        assertThat(notificationRepository.count()).isEqualTo(1);

        mockMvc.perform(post("/api/admin/notifications/{id}/acknowledge", UUID.randomUUID()).header("Authorization", bearer(admin)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("NOTIFICATION_NOT_FOUND"));
        mockMvc.perform(post("/api/admin/notifications/not-a-uuid/acknowledge").header("Authorization", bearer(admin)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void acknowledgeAllOnlyTouchesUnacknowledged() throws Exception {
        String admin = login(ADMIN_EMAIL, "Admin123!");
        saved(AdminNotificationType.EMAIL_DELIVERY_FAILURE, "a", Instant.parse("2026-01-01T10:00:00Z"));
        saved(AdminNotificationType.EMAIL_DELIVERY_FAILURE, "b", Instant.parse("2026-01-02T10:00:00Z"));
        AdminNotification already = saved(AdminNotificationType.SMTP_CONNECTIVITY_FAILURE, "c", Instant.parse("2026-01-03T10:00:00Z"));
        acknowledge(admin, already.getId());
        Instant alreadyAt = notificationRepository.findById(already.getId()).orElseThrow().getAcknowledgedAt();

        mockMvc.perform(post("/api/admin/notifications/acknowledge-all").header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.acknowledged").value(2));
        assertThat(notificationService.countUnacknowledged()).isZero();
        assertThat(notificationRepository.findById(already.getId()).orElseThrow().getAcknowledgedAt()).isEqualTo(alreadyAt);

        mockMvc.perform(post("/api/admin/notifications/acknowledge-all").header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.acknowledged").value(0));
    }

    @Test
    void deleteRemovesAcknowledgedOrUnacknowledgedNotification() throws Exception {
        String admin = login(ADMIN_EMAIL, "Admin123!");
        AdminNotification open = saved(AdminNotificationType.EMAIL_DELIVERY_FAILURE, "open", Instant.parse("2026-01-01T10:00:00Z"));
        AdminNotification acked = saved(AdminNotificationType.EMAIL_DELIVERY_FAILURE, "acked", Instant.parse("2026-01-02T10:00:00Z"));
        acknowledge(admin, acked.getId());

        mockMvc.perform(delete("/api/admin/notifications/{id}", open.getId()).header("Authorization", bearer(admin)))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/admin/notifications/{id}", acked.getId()).header("Authorization", bearer(admin)))
                .andExpect(status().isNoContent());
        assertThat(notificationRepository.count()).isZero();

        mockMvc.perform(delete("/api/admin/notifications/{id}", open.getId()).header("Authorization", bearer(admin)))
                .andExpect(status().isNotFound());
    }

    @Test
    void onlyAdminsCanUseNotificationEndpoints() throws Exception {
        AdminNotification n = saved(AdminNotificationType.EMAIL_DELIVERY_FAILURE, "x", Instant.parse("2026-01-01T10:00:00Z"));
        User manager = user("notif.manager@example.com", UserRole.MANAGER);
        User recruit = user("notif.recruit@example.com", UserRole.RECRUIT);
        User pending = user("notif.pending@example.com", UserRole.PENDING);

        for (User u : new User[] {manager, recruit, pending}) {
            String token = login(u.getEmail(), "Password123!");
            mockMvc.perform(get("/api/admin/notifications").header("Authorization", bearer(token)))
                    .andExpect(status().isForbidden());
            mockMvc.perform(post("/api/admin/notifications/{id}/acknowledge", n.getId()).header("Authorization", bearer(token)))
                    .andExpect(status().isForbidden());
            mockMvc.perform(post("/api/admin/notifications/acknowledge-all").header("Authorization", bearer(token)))
                    .andExpect(status().isForbidden());
            mockMvc.perform(delete("/api/admin/notifications/{id}", n.getId()).header("Authorization", bearer(token)))
                    .andExpect(status().isForbidden());
        }
        mockMvc.perform(get("/api/admin/notifications")).andExpect(status().isUnauthorized());
        assertThat(notificationRepository.findById(n.getId()).orElseThrow().getAcknowledgedAt()).isNull();
    }

    @Test
    void recordCommitsEvenWhenCallerTransactionRollsBack() {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            notificationService.record(AdminNotificationType.EMAIL_DELIVERY_FAILURE, "  survives rollback  ");
            throw new IllegalStateException("outer failure");
        })).isInstanceOf(IllegalStateException.class);

        assertThat(notificationRepository.findAll())
                .singleElement()
                .satisfies(n -> {
                    assertThat(n.getDescription()).isEqualTo("survives rollback");
                    assertThat(n.getCreatedAt()).isNotNull();
                    assertThat(n.getAcknowledgedAt()).isNull();
                });
    }

    @Test
    void recordTruncatesLongAndBlankDescriptions() {
        notificationService.record(AdminNotificationType.EMAIL_DELIVERY_FAILURE, "x".repeat(1500));
        notificationService.record(AdminNotificationType.SMTP_CONNECTIVITY_FAILURE, "   ");
        assertThat(notificationRepository.findAll())
                .extracting(AdminNotification::getDescription)
                .anySatisfy(d -> assertThat(d).hasSize(AdminNotification.MAX_DESCRIPTION_LENGTH).endsWith("…"))
                .anySatisfy(d -> assertThat(d).isEqualTo("(no details)"));
    }

    @Test
    void acknowledgerDeletionKeepsNotificationWithNullAcknowledger() throws Exception {
        User temp = user("temp.admin@example.com", UserRole.ADMIN);
        String token = login(temp.getEmail(), "Password123!");
        AdminNotification n = saved(AdminNotificationType.EMAIL_DELIVERY_FAILURE, "x", Instant.parse("2026-01-01T10:00:00Z"));
        acknowledge(token, n.getId());

        userRepository.deleteById(temp.getId());

        AdminNotification after = notificationRepository.findById(n.getId()).orElseThrow();
        assertThat(after.getAcknowledgedAt()).isNotNull();
        assertThat(after.getAcknowledgedBy()).isNull();
    }

    private void acknowledge(String token, UUID id) throws Exception {
        mockMvc.perform(post("/api/admin/notifications/{id}/acknowledge", id).header("Authorization", bearer(token)))
                .andExpect(status().isOk());
    }

    private AdminNotification saved(AdminNotificationType type, String description, Instant createdAt) {
        AdminNotification n = new AdminNotification();
        n.setType(type);
        n.setDescription(description);
        n.setCreatedAt(createdAt);
        return notificationRepository.saveAndFlush(n);
    }

    private User user(String email, UserRole role) {
        userRepository.findByEmailIgnoreCase(email).ifPresent(userRepository::delete);
        User u = new User();
        u.setEmail(email);
        u.setName(email.substring(0, email.indexOf('@')));
        u.setPasswordHash(passwordEncoder.encode("Password123!"));
        u.setRole(role);
        u.setAccountStatus(AccountStatus.ACTIVE);
        u.setTokensValidAfter(Instant.now().minusSeconds(60));
        return userRepository.saveAndFlush(u);
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }

    private String login(String email, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("token").asText();
    }
}
