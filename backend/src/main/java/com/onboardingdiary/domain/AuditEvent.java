package com.onboardingdiary.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** One field-level change of a diary record (US-62). Append-only: never updated or deleted except with its parent. */
@Entity
@Immutable
@Table(name = "audit_events")
@Getter
@Setter
@NoArgsConstructor
public class AuditEvent {

    @Id
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "id", length = 36, nullable = false, updatable = false)
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(name = "entity_type", nullable = false, updatable = false, length = 16)
    private DiaryEntityType entityType;

    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "entity_id", nullable = false, updatable = false, length = 36)
    private UUID entityId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "actor_id", nullable = false, updatable = false)
    private User actor;

    @Enumerated(EnumType.STRING)
    @Column(name = "actor_role", nullable = false, updatable = false, length = 32)
    private UserRole actorRole;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;

    @Column(name = "field", nullable = false, updatable = false, length = 64)
    private String field;

    // Long text read as a plain string (text / longtext / large varchar, see 018-audit-events), not a LOB.
    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "old_value", updatable = false)
    private String oldValue;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "new_value", updatable = false)
    private String newValue;

    @Column(name = "draft", nullable = false, updatable = false)
    private boolean draft;
}
