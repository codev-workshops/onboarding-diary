package com.onboardingdiary.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "users")
@Getter
@Setter
@NoArgsConstructor
public class User extends BaseEntity {

    @Column(name = "email", length = 255, nullable = false, unique = true)
    private String email;

    @Column(name = "password_hash", length = 255, nullable = false)
    private String passwordHash;

    @Column(name = "name", length = 120, nullable = false)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", length = 32, nullable = false)
    private UserRole role = UserRole.PENDING;

    @Enumerated(EnumType.STRING)
    @Column(name = "account_status", length = 32, nullable = false)
    private AccountStatus accountStatus = AccountStatus.ACTIVE;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "department_id")
    private Department department;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "manager_id")
    private User manager;

    @Column(name = "start_date")
    private LocalDate startDate;

    /** System-set date the user first received the RECRUIT role (ADR-39); never modified by profile edits. */
    @Column(name = "recruit_since")
    private LocalDate recruitSince;

    @Column(name = "tokens_valid_after", nullable = false)
    private Instant tokensValidAfter;

    @Column(name = "must_change_password", nullable = false)
    private boolean mustChangePassword;

    @Column(name = "temp_password_expires_at")
    private Instant tempPasswordExpiresAt;

    /** Written only by a JPQL bulk update so a sign-in never bumps {@code version} (ADR-30). */
    @Column(name = "last_login_at", updatable = false, insertable = false)
    private Instant lastLoginAt;

    @Column(name = "password_changed_at", nullable = false)
    private Instant passwordChangedAt;

    @Column(name = "email_verified_at")
    private Instant emailVerifiedAt;

    @Override
    protected void assignIdIfMissing() {
        super.assignIdIfMissing();
        if (this.tokensValidAfter == null) {
            this.tokensValidAfter = getCreatedAt();
        }
        if (this.passwordChangedAt == null) {
            this.passwordChangedAt = getCreatedAt();
        }
    }
}
