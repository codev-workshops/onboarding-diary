package com.onboardingdiary.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import liquibase.Contexts;
import liquibase.LabelExpression;
import liquibase.Liquibase;
import liquibase.database.Database;
import liquibase.database.DatabaseFactory;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.test.context.ActiveProfiles;

/**
 * Changeset 015 on a database migrated to 014 with existing tasks: owner_id becomes creator_id and
 * assignee_id is backfilled from it. Runs in a scratch schema/database of the configured vendor.
 */
@SpringBootTest
@ActiveProfiles("test")
class TaskCreatorAssigneeMigrationTest {

    private static final String MASTER = "db/changelog/db.changelog-master.yaml";
    private static final String BEFORE_015 = "db/changelog-before-015.yaml";

    @Autowired private Environment environment;

    @Test
    void migratesExistingTasksWithCreatorEqualToAssignee() throws Exception {
        String url = environment.getRequiredProperty("spring.datasource.url");
        String user = environment.getProperty("spring.datasource.username", "sa");
        String password = environment.getProperty("spring.datasource.password", "");
        String scratch = "od_mig015_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);

        if (url.startsWith("jdbc:h2:")) {
            // Without DATABASE_TO_LOWER: standalone Liquibase misses its own history table across runs.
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
        migrate(BEFORE_015, connections, schema);

        String recruitId = UUID.randomUUID().toString();
        String taskId = UUID.randomUUID().toString();
        Timestamp now = Timestamp.from(Instant.now());
        try (PreparedStatement ps = conn.prepareStatement(
                "insert into users (id, email, password_hash, name, role, account_status, tokens_valid_after,"
                        + " version, created_at, updated_at, password_changed_at)"
                        + " values (?, 'legacy@mig.test', 'x', 'Legacy Recruit', 'RECRUIT', 'ACTIVE', ?, 0, ?, ?, ?)")) {
            ps.setString(1, recruitId);
            ps.setTimestamp(2, now);
            ps.setTimestamp(3, now);
            ps.setTimestamp(4, now);
            ps.setTimestamp(5, now);
            ps.executeUpdate();
        }
        String categoryId = singleString(conn, "select id from task_categories where code = 'TRAINING'");
        try (PreparedStatement ps = conn.prepareStatement(
                "insert into tasks (id, owner_id, entry_date, title, description, category_id, status, priority,"
                        + " version, created_at, updated_at)"
                        + " values (?, ?, date '2026-12-01', 'Legacy task', 'Before 015', ?, 'TODO', 'LOW', 0, ?, ?)")) {
            ps.setString(1, taskId);
            ps.setString(2, recruitId);
            ps.setString(3, categoryId);
            ps.setTimestamp(4, now);
            ps.setTimestamp(5, now);
            ps.executeUpdate();
        }

        migrate(MASTER, connections, schema);

        try (PreparedStatement ps = conn.prepareStatement(
                "select creator_id, assignee_id, due_date, estimate_hours from tasks where id = ?")) {
            ps.setString(1, taskId);
            try (ResultSet rs = ps.executeQuery()) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getString("creator_id")).isEqualTo(recruitId);
                assertThat(rs.getString("assignee_id")).isEqualTo(recruitId);
                assertThat(rs.getObject("due_date")).isNull();
                assertThat(rs.getObject("estimate_hours")).isNull();
            }
        }
        assertThatThrownBy(() -> exec(conn,
                "update tasks set assignee_id = null where id = '" + taskId + "'"))
                .isInstanceOf(SQLException.class);
        assertThatThrownBy(() -> exec(conn,
                "update tasks set assignee_id = '" + UUID.randomUUID() + "' where id = '" + taskId + "'"))
                .isInstanceOf(SQLException.class);
    }

    /** Each run uses its own connection, as an application restart would. */
    private static void migrate(String changelog, ConnectionFactory connections, String schema) throws Exception {
        try (Connection conn = connections.open()) {
            Database database = DatabaseFactory.getInstance()
                    .findCorrectDatabaseImplementation(new JdbcConnection(conn));
            if (schema != null) {
                database.setDefaultSchemaName(schema);
            }
            new Liquibase(changelog, new ClassLoaderResourceAccessor(), database)
                    .update(new Contexts(), new LabelExpression());
        }
    }

    @FunctionalInterface
    private interface ConnectionFactory {
        Connection open() throws SQLException;
    }

    private static String singleString(Connection conn, String sql) throws SQLException {
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            assertThat(rs.next()).isTrue();
            return rs.getString(1);
        }
    }

    private static void exec(Connection conn, String sql) throws SQLException {
        try (Statement st = conn.createStatement()) {
            st.execute(sql);
        }
    }
}
