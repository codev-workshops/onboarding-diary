package com.onboardingdiary.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.Date;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import liquibase.integration.spring.SpringLiquibase;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

/**
 * Verifies changesets 020-event-timestamps and 021-recruit-since upgrading from 019 with pre-existing
 * tasks, issues, audit_events and users across H2, PostgreSQL and MariaDB.
 */
@Tag("migration")
class EventTimestampsAndRecruitSinceMigrationTest {

    private static final String MASTER = "db/changelog/db.changelog-master.yaml";
    private static final String BEFORE_020 = "db/changelog-before-020.yaml";

    @Test
    void backfillsEventTimestampsAndRecruitSincePortably() throws Exception {
        String url = env("SPRING_DATASOURCE_URL", "jdbc:h2:mem:");
        String user = env("SPRING_DATASOURCE_USERNAME", "sa");
        String password = env("SPRING_DATASOURCE_PASSWORD", "");
        String scratch = "od_mig020_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);

        if (url.startsWith("jdbc:h2:")) {
            String h2Url = "jdbc:h2:mem:" + scratch + ";MODE=STRICT";
            try (Connection conn = DriverManager.getConnection(h2Url, "sa", "")) {
                verifyMigration(conn, () -> DriverManager.getConnection(h2Url, "sa", ""), null);
            }
        } else if (url.startsWith("jdbc:postgresql:")) {
            try (Connection conn = DriverManager.getConnection(url, user, password)) {
                exec(conn, "create schema " + scratch);
                try {
                    verifyMigration(conn, () -> DriverManager.getConnection(url, user, password), scratch);
                } finally {
                    exec(conn, "drop schema " + scratch + " cascade");
                }
            }
        } else if (url.startsWith("jdbc:mariadb:")) {
            try (Connection admin = DriverManager.getConnection(url, user, password)) {
                try {
                    exec(admin, "create database " + scratch);
                } catch (SQLException e) {
                    Assumptions.abort("No privilege to create scratch database: " + e.getMessage());
                }
                String scratchUrl = url.replaceFirst("/[^/?]+(\\?|$)", "/" + scratch + "$1");
                try (Connection conn = DriverManager.getConnection(scratchUrl, user, password)) {
                    verifyMigration(conn, () -> DriverManager.getConnection(scratchUrl, user, password), null);
                } finally {
                    exec(admin, "drop database " + scratch);
                }
            }
        } else {
            Assumptions.abort("Unsupported database " + url);
        }
    }

    private void verifyMigration(Connection conn, ConnectionFactory connections, String schema) throws Exception {
        if (schema != null) {
            exec(conn, "set search_path to " + schema);
        }
        migrate(BEFORE_020, connections, schema);

        Instant tCreated = Instant.parse("2026-09-10T10:00:00Z");
        Instant tPublished = Instant.parse("2026-09-11T12:00:00Z");
        Instant tResolved = Instant.parse("2026-09-14T15:30:00Z");
        Instant tCompleted = Instant.parse("2026-09-15T16:45:00Z");
        Instant tDirectOpen = Instant.parse("2026-09-12T08:00:00Z");

        String recruitWithStart = UUID.randomUUID().toString();
        String recruitWithoutStart = UUID.randomUUID().toString();
        String managerId = UUID.randomUUID().toString();

        insertUser(conn, recruitWithStart, "r1@mig020.test", "RECRUIT", LocalDate.of(2026, 8, 1), tCreated);
        insertUser(conn, recruitWithoutStart, "r2@mig020.test", "RECRUIT", null, tCreated);
        insertUser(conn, managerId, "m1@mig020.test", "MANAGER", LocalDate.of(2025, 1, 1), tCreated);

        String categoryId = singleString(conn, "select id from task_categories where code = 'TRAINING'");

        String taskCompletedWithAudit = UUID.randomUUID().toString();
        String taskCompletedNoAudit = UUID.randomUUID().toString();
        String taskTodo = UUID.randomUUID().toString();

        insertTask(conn, taskCompletedWithAudit, recruitWithStart, categoryId, "COMPLETED", tCreated);
        insertTask(conn, taskCompletedNoAudit, recruitWithStart, categoryId, "COMPLETED", tCreated);
        insertTask(conn, taskTodo, recruitWithStart, categoryId, "TODO", tCreated);

        insertAudit(conn, "TASK", taskCompletedWithAudit, recruitWithStart, "RECRUIT", tCompleted,
                "Status", "In Progress", "Completed", false);

        String issueDraftToResolved = UUID.randomUUID().toString();
        String issueDirectOpen = UUID.randomUUID().toString();
        String issueDraft = UUID.randomUUID().toString();
        String issueLegacyResolvedNoAudit = UUID.randomUUID().toString();

        insertIssue(conn, issueDraftToResolved, recruitWithStart, "RESOLVED", tCreated);
        insertIssue(conn, issueDirectOpen, recruitWithStart, "OPEN", tDirectOpen);
        insertIssue(conn, issueDraft, recruitWithStart, "DRAFT", tCreated);
        insertIssue(conn, issueLegacyResolvedNoAudit, recruitWithStart, "RESOLVED", tCreated);

        insertAudit(conn, "ISSUE", issueDraftToResolved, recruitWithStart, "RECRUIT", tPublished,
                "Status", "Draft", "Open", false);
        insertAudit(conn, "ISSUE", issueDraftToResolved, recruitWithStart, "RECRUIT", tResolved,
                "Status", "In Progress", "Resolved", false);
        insertAudit(conn, "ISSUE", issueDirectOpen, recruitWithStart, "RECRUIT", tDirectOpen,
                "Created", null, "Direct open issue", false);

        migrate(MASTER, connections, schema);

        // Verify tasks.completed_at
        assertThat(singleTimestamp(conn, "select completed_at from tasks where id = ?", taskCompletedWithAudit))
                .isEqualTo(tCompleted);
        assertThat(singleTimestamp(conn, "select completed_at from tasks where id = ?", taskCompletedNoAudit))
                .isNull();
        assertThat(singleTimestamp(conn, "select completed_at from tasks where id = ?", taskTodo))
                .isNull();

        // Verify issues.published_at and resolved_at
        assertThat(singleTimestamp(conn, "select published_at from issues where id = ?", issueDraftToResolved))
                .isEqualTo(tPublished);
        assertThat(singleTimestamp(conn, "select resolved_at from issues where id = ?", issueDraftToResolved))
                .isEqualTo(tResolved);
        assertThat(singleTimestamp(conn, "select published_at from issues where id = ?", issueDirectOpen))
                .isEqualTo(tDirectOpen);
        assertThat(singleTimestamp(conn, "select resolved_at from issues where id = ?", issueDirectOpen))
                .isNull();
        assertThat(singleTimestamp(conn, "select published_at from issues where id = ?", issueDraft))
                .isNull();
        assertThat(singleTimestamp(conn, "select resolved_at from issues where id = ?", issueDraft))
                .isNull();
        assertThat(singleTimestamp(conn, "select published_at from issues where id = ?", issueLegacyResolvedNoAudit))
                .isNull();
        assertThat(singleTimestamp(conn, "select resolved_at from issues where id = ?", issueLegacyResolvedNoAudit))
                .isNull();

        // Verify users.recruit_since
        assertThat(singleDate(conn, "select recruit_since from users where id = ?", recruitWithStart))
                .isEqualTo(LocalDate.of(2026, 8, 1));
        assertThat(singleDate(conn, "select recruit_since from users where id = ?", recruitWithoutStart))
                .isEqualTo(LocalDate.of(2026, 9, 10));
        assertThat(singleDate(conn, "select recruit_since from users where id = ?", managerId))
                .isNull();
    }

    private void insertUser(Connection conn, String id, String email, String role,
                            LocalDate startDate, Instant createdAt) throws SQLException {
        Timestamp ts = Timestamp.from(createdAt);
        try (PreparedStatement ps = conn.prepareStatement(
                "insert into users (id, email, password_hash, name, role, account_status, start_date,"
                        + " tokens_valid_after, version, created_at, updated_at, password_changed_at)"
                        + " values (?, ?, 'x', 'User', ?, 'ACTIVE', ?, ?, 0, ?, ?, ?)")) {
            ps.setString(1, id);
            ps.setString(2, email);
            ps.setString(3, role);
            if (startDate != null) {
                ps.setDate(4, Date.valueOf(startDate));
            } else {
                ps.setNull(4, java.sql.Types.DATE);
            }
            ps.setTimestamp(5, ts);
            ps.setTimestamp(6, ts);
            ps.setTimestamp(7, ts);
            ps.setTimestamp(8, ts);
            ps.executeUpdate();
        }
    }

    private void insertTask(Connection conn, String id, String userId, String categoryId,
                            String status, Instant createdAt) throws SQLException {
        Timestamp ts = Timestamp.from(createdAt);
        try (PreparedStatement ps = conn.prepareStatement(
                "insert into tasks (id, creator_id, assignee_id, entry_date, title, description,"
                        + " category_id, status, priority, version, created_at, updated_at)"
                        + " values (?, ?, ?, date '2026-09-10', 'Task', 'Desc', ?, ?, 'MEDIUM', 0, ?, ?)")) {
            ps.setString(1, id);
            ps.setString(2, userId);
            ps.setString(3, userId);
            ps.setString(4, categoryId);
            ps.setString(5, status);
            ps.setTimestamp(6, ts);
            ps.setTimestamp(7, ts);
            ps.executeUpdate();
        }
    }

    private void insertIssue(Connection conn, String id, String ownerId, String status, Instant createdAt)
            throws SQLException {
        Timestamp ts = Timestamp.from(createdAt);
        try (PreparedStatement ps = conn.prepareStatement(
                "insert into issues (id, owner_id, entry_date, title, description, severity, status,"
                        + " version, created_at, updated_at)"
                        + " values (?, ?, date '2026-09-10', 'Issue', 'Desc', 'HIGH', ?, 0, ?, ?)")) {
            ps.setString(1, id);
            ps.setString(2, ownerId);
            ps.setString(3, status);
            ps.setTimestamp(4, ts);
            ps.setTimestamp(5, ts);
            ps.executeUpdate();
        }
    }

    private void insertAudit(Connection conn, String entityType, String entityId, String actorId,
                             String actorRole, Instant occurredAt, String field,
                             String oldValue, String newValue, boolean draft) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "insert into audit_events (id, entity_type, entity_id, actor_id, actor_role,"
                        + " occurred_at, field, old_value, new_value, draft)"
                        + " values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
            ps.setString(1, UUID.randomUUID().toString());
            ps.setString(2, entityType);
            ps.setString(3, entityId);
            ps.setString(4, actorId);
            ps.setString(5, actorRole);
            ps.setTimestamp(6, Timestamp.from(occurredAt));
            ps.setString(7, field);
            ps.setString(8, oldValue);
            ps.setString(9, newValue);
            ps.setBoolean(10, draft);
            ps.executeUpdate();
        }
    }

    private Instant singleTimestamp(Connection conn, String sql, String id) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                assertThat(rs.next()).isTrue();
                Timestamp ts = rs.getTimestamp(1);
                return ts == null ? null : ts.toInstant();
            }
        }
    }

    private LocalDate singleDate(Connection conn, String sql, String id) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                assertThat(rs.next()).isTrue();
                Date d = rs.getDate(1);
                return d == null ? null : d.toLocalDate();
            }
        }
    }

    private void migrate(String changeLog, ConnectionFactory connections, String schema) throws Exception {
        try (Connection c = connections.open()) {
            if (schema != null) {
                exec(c, "set search_path to " + schema);
            }
            SpringLiquibase liquibase = new SpringLiquibase();
            liquibase.setDataSource(new SingleConnectionDataSource(c, true));
            liquibase.setChangeLog("classpath:" + changeLog);
            liquibase.setResourceLoader(new DefaultResourceLoader());
            if (schema != null) {
                liquibase.setDefaultSchema(schema);
            }
            liquibase.afterPropertiesSet();
        }
    }

    private static void exec(Connection conn, String sql) throws SQLException {
        try (Statement st = conn.createStatement()) {
            st.execute(sql);
        }
    }

    private static String singleString(Connection conn, String sql) throws SQLException {
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            assertThat(rs.next()).isTrue();
            return rs.getString(1);
        }
    }

    private static String env(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value;
    }

    @FunctionalInterface
    private interface ConnectionFactory {
        Connection open() throws SQLException;
    }
}
