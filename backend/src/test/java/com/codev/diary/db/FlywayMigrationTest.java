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
    void baselineMigrationIsAppliedToH2() {
        MigrationInfo current = flyway.info().current();
        assertThat(current).isNotNull();
        assertThat(current.getVersion().getVersion()).isEqualTo("1");
        assertThat(current.getState().isApplied()).isTrue();

        String databaseProduct = jdbcTemplate.execute(
                (java.sql.Connection c) -> c.getMetaData().getDatabaseProductName());
        assertThat(databaseProduct).isEqualTo("H2");

        String baseline = jdbcTemplate.queryForObject(
                "SELECT meta_value FROM app_metadata WHERE meta_key = 'schema.baseline'", String.class);
        assertThat(baseline).isEqualTo("1");
    }
}
