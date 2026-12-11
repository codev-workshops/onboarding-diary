package com.codev.diary.db;

import static org.assertj.core.api.Assertions.assertThat;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
class FlywayMigrationTest {

    @Autowired
    private Flyway flyway;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void migrationsAreAppliedToH2() {
        MigrationInfo current = flyway.info().current();
        assertThat(current).isNotNull();
        assertThat(Integer.parseInt(current.getVersion().getVersion())).isGreaterThanOrEqualTo(2);
        assertThat(current.getState().isApplied()).isTrue();

        String databaseProduct = jdbcTemplate.execute(
                (java.sql.Connection c) -> c.getMetaData().getDatabaseProductName());
        assertThat(databaseProduct).isEqualTo("H2");

        String baseline = jdbcTemplate.queryForObject(
                "SELECT meta_value FROM app_metadata WHERE meta_key = 'schema.baseline'", String.class);
        assertThat(baseline).isEqualTo("1");
    }

    @Test
    void seedAccountsUseBcryptHashesAndManagerAssignment() {
        var rows = jdbcTemplate.queryForList(
                "SELECT u.email, u.role, u.password_hash, u.active, u.must_change_password, m.email AS manager_email "
                        + "FROM users u LEFT JOIN users m ON m.id = u.manager_id WHERE u.email LIKE '%@onboarding.local'"
                        + " ORDER BY u.email");
        assertThat(rows).extracting(r -> r.get("EMAIL"))
                .containsExactly("admin@onboarding.local", "manager@onboarding.local", "recruit@onboarding.local");
        assertThat(rows).extracting(r -> r.get("ROLE")).containsExactly("ADMIN", "MANAGER", "RECRUIT");
        assertThat(rows).allSatisfy(r -> {
            assertThat((String) r.get("PASSWORD_HASH")).startsWith("$2a$10$").hasSize(60);
            assertThat(r.get("ACTIVE")).isEqualTo(true);
            assertThat(r.get("MUST_CHANGE_PASSWORD")).isEqualTo(false);
        });
        assertThat(rows.get(2).get("MANAGER_EMAIL")).isEqualTo("manager@onboarding.local");
    }
}
