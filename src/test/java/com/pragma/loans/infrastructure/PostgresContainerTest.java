package com.pragma.loans.infrastructure;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import javax.sql.DataSource;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Mismas migraciones contra PostgreSQL real. Se omite automáticamente si no
 * hay Docker disponible (las pruebas H2 cubren el resto).
 */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
@Transactional
class PostgresContainerTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private DataSource dataSource;

    @Test
    void flywayAppliedAllMigrationsAndHibernateValidatedTheSchema() {
        List<String> versions = jdbc.queryForList(
                "SELECT version FROM flyway_schema_history WHERE success ORDER BY installed_rank", String.class);
        assertThat(versions).containsExactly("1", "2", "3", "4");
    }

    @Test
    void customerLoansQueryUsesCompositeIndex() {
        jdbc.execute("SET LOCAL enable_seqscan = off");
        List<String> plan = jdbc.queryForList(
                "EXPLAIN SELECT id, status FROM loan WHERE customer_id = 1 ORDER BY application_date DESC",
                String.class);
        assertThat(String.join("\n", plan)).contains("idx_loan_customer_date");
    }

    @Test
    void legacyMigrationRunsOnPostgres() {
        for (String phone : List.of("3001111111", "3009999999")) {
            jdbc.update("""
                    INSERT INTO loan_application (customer_first_name, customer_last_name, customer_email,
                        customer_id_number, customer_phone, customer_city, customer_country, loan_amount,
                        loan_term_months, interest_rate, loan_status, assigned_agent_id, assigned_agent_name,
                        assigned_branch, outstanding_balance, risk_bureau_name, risk_report_score,
                        fraud_check_status, fraud_check_score, updated_at)
                    VALUES ('María', 'García', 'maria@correo.com', '52000111', ?, 'Bogotá', 'Colombia', 5000,
                            12, 0.15, 'DISBURSED', 900, 'Laura Ríos', 'Sucursal Norte', 3000, 'DataCredito', 710,
                            'APPROVED', 8, now() + make_interval(secs => ?))
                    """, phone, phone.endsWith("9") ? 10 : 0);
        }
        ScriptUtils.executeSqlScript(DataSourceUtils.getConnection(dataSource),
                new ClassPathResource("db/migration/V4__migrate_legacy_data.sql"));

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM customer", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT phone FROM customer", String.class)).isEqualTo("3009999999");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM loan", Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM agent", Integer.class)).isEqualTo(1);
    }

    @Test
    void foreignKeysAreEnforced() {
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO payment (loan_id, principal_portion, interest_portion, payment_date, payment_type,
                                     status, created_at)
                VALUES (999999, 10, 0, CURRENT_DATE, 'INSTALLMENT', 'COMPLETED', now())
                """)).isInstanceOf(DataIntegrityViolationException.class);
    }
}
