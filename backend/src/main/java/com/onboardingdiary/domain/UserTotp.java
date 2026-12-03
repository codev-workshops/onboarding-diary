package com.onboardingdiary.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** One authenticator per user (ADR-13); "enrolled" means {@code enrolledAt != null}. */
@Entity
@Table(name = "user_totp")
@Getter
@Setter
@NoArgsConstructor
public class UserTotp extends BaseEntity {

    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "user_id", length = 36, nullable = false, updatable = false, unique = true)
    private UUID userId;

    @Column(name = "secret_encrypted", length = 255)
    private String secretEncrypted;

    @Column(name = "enrolled_at")
    private Instant enrolledAt;

    @Column(name = "last_used_step", nullable = false)
    private long lastUsedStep;

    @Column(name = "pending_secret_encrypted", length = 255)
    private String pendingSecretEncrypted;

    @Column(name = "pending_expires_at")
    private Instant pendingExpiresAt;

    @Column(name = "step_up_failures", nullable = false)
    private int stepUpFailures;

    public boolean isEnrolled() {
        return enrolledAt != null && secretEncrypted != null;
    }

    public void clearPending() {
        this.pendingSecretEncrypted = null;
        this.pendingExpiresAt = null;
    }
}
