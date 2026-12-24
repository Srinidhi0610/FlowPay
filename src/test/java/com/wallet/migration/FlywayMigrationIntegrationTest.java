package com.wallet.migration;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class FlywayMigrationIntegrationTest {

    @Test
    @DisplayName("Flyway migrates a completely clean database from V1 through V2")
    void migrateCleanDatabase() {
        DataSource dataSource = new DriverManagerDataSource(
                "jdbc:h2:mem:flyway_clean;DB_CLOSE_DELAY=-1;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE",
                "sa",
                ""
        );

        Flyway flyway = Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .baselineOnMigrate(true)
                .baselineVersion("1")
                .load();

        var result = flyway.migrate();
        assertEquals(5, result.migrationsExecuted);

        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        Integer usersCount = jdbc.queryForObject("SELECT COUNT(*) FROM users", Integer.class);
        Integer auditCount = jdbc.queryForObject("SELECT COUNT(*) FROM audit_logs", Integer.class);
        Integer historyCount = jdbc.queryForObject("SELECT COUNT(*) FROM transfer_status_history", Integer.class);
        Integer fraudCount = jdbc.queryForObject("SELECT COUNT(*) FROM fraud_cases", Integer.class);
        Integer reconCount = jdbc.queryForObject("SELECT COUNT(*) FROM reconciliation_runs", Integer.class);
        assertEquals(0, usersCount);
        assertEquals(0, auditCount);
        assertEquals(0, historyCount);
        assertEquals(0, fraudCount);
        assertEquals(0, reconCount);
    }

    @Test
    @DisplayName("Flyway safely baselines an existing pre-Flyway database and assigns CUSTOMER role to existing users")
    void migrateExistingDatabasePreservesDataAndAssignsCustomerRole() throws Exception {
        DataSource dataSource = new DriverManagerDataSource(
                "jdbc:h2:mem:flyway_existing;DB_CLOSE_DELAY=-1;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE",
                "sa",
                ""
        );
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);

        // Simulate existing database created from V1 schema before Flyway was introduced
        String v1Sql = new ClassPathResource("db/migration/V1__baseline_schema.sql")
                .getContentAsString(StandardCharsets.UTF_8);
        jdbc.execute(v1Sql);
        jdbc.update("INSERT INTO users (name, email, password_hash) VALUES (?, ?, ?)",
                "Legacy User", "legacy@example.com", "hashed");

        Flyway flyway = Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .baselineOnMigrate(true)
                .baselineVersion("1")
                .load();

        var result = flyway.migrate();
        assertEquals(4, result.migrationsExecuted, "V2, V4, V6 and V7 should execute on baselined existing DB");

        String role = jdbc.queryForObject(
                "SELECT role FROM users WHERE email = ?", String.class, "legacy@example.com");
        assertEquals("CUSTOMER", role);
        assertNotNull(jdbc.queryForObject("SELECT COUNT(*) FROM audit_logs", Integer.class));
        assertNotNull(jdbc.queryForObject("SELECT COUNT(*) FROM transfer_status_history", Integer.class));
        assertNotNull(jdbc.queryForObject("SELECT COUNT(*) FROM fraud_cases", Integer.class));
        assertNotNull(jdbc.queryForObject("SELECT COUNT(*) FROM reconciliation_discrepancies", Integer.class));
    }
}
