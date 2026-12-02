package com.pragma.loans.infrastructure;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Connection;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Carga filas en la tabla legacy con las redundancias e inconsistencias
 * típicas del modelo no normalizado y ejecuta la migración V4.
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class LegacyMigrationIntegrationTest {

    private static final String MIGRATION = "db/migration/V4__migrate_legacy_data.sql";

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private DataSource dataSource;

    @BeforeEach
    void loadLegacyRows() {
        // Mismo cliente en 2 solicitudes; el teléfono cambió en la segunda (anomalía de actualización).
        insertLegacy("María", "García", "maria@correo.com", "52000111", "3001111111", "Bogotá", "Colombia",
                15000.00, 24, 0.1800, "APPROVED", 900, "Sucursal Norte", "Laura Ríos", 15000.00,
                "DataCredito", 710, "APPROVED", 12, "2025-01-10 09:00:00");
        insertLegacy("María", "García", "maria@correo.com", "52000111", "3009999999", "Bogotá", "Colombia",
                5000.00, 12, 0.1500, "DISBURSED", 900, "Sucursal Norte", "Laura Ríos", 3000.00,
                "DataCredito", 715, "APPROVED", 8, "2025-06-01 09:00:00");
        // Otro cliente, mismo agente y sucursal (repetidos en el legacy).
        insertLegacy("Carlos", "López", "carlos@correo.com", "80000222", "3102222222", "Medellín", "Colombia",
                8000.00, 12, 0.1400, "PENDING", 900, "Sucursal Norte", "Laura Ríos", null,
                null, null, null, null, "2025-07-15 09:00:00");
    }

    private void insertLegacy(String first, String last, String email, String doc, String phone, String city,
                              String country, double amount, int term, double rate, String status, long agentId,
                              String branch, String agentName, Double outstanding, String bureau, Integer riskScore,
                              String fraudStatus, Integer fraudScore, String updatedAt) {
        jdbc.update("""
                INSERT INTO loan_application (customer_first_name, customer_last_name, customer_email,
                    customer_id_number, customer_phone, customer_city, customer_country, credit_score,
                    monthly_income, monthly_expenses, employment_type, loan_amount, loan_term_months,
                    interest_rate, monthly_payment, loan_status, assigned_agent_id, assigned_agent_name,
                    assigned_branch, outstanding_balance, risk_bureau_name, risk_report_score,
                    fraud_check_status, fraud_check_score, payment_history, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, 6000000, 2500000, 'employed', ?, ?, ?, 999.99, ?, ?, ?, ?, ?, ?, ?,
                        ?, ?, '2025-02-10:500;2025-03-10:500', CAST(? AS TIMESTAMP), CAST(? AS TIMESTAMP))
                """, first, last, email, doc, phone, city, country, riskScore, amount, term, rate, status, agentId,
                agentName, branch, outstanding, bureau, riskScore, fraudStatus, fraudScore, updatedAt, updatedAt);
    }

    private void runMigration() {
        Connection connection = DataSourceUtils.getConnection(dataSource);
        ScriptUtils.executeSqlScript(connection, new ClassPathResource(MIGRATION));
    }

    private int count(String sql) {
        return jdbc.queryForObject(sql, Integer.class);
    }

    @Test
    void deduplicatesCustomersAgentsBranchesAndCatalogs() {
        runMigration();

        assertThat(count("SELECT COUNT(*) FROM customer WHERE document_number IN ('52000111', '80000222')")).isEqualTo(2);
        assertThat(count("SELECT COUNT(*) FROM agent WHERE employee_code = '900'")).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM branch WHERE code = 'SUCURSAL_NORTE'")).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM city WHERE name IN ('Bogotá', 'Medellín')")).isEqualTo(2);
        assertThat(count("SELECT COUNT(*) FROM country WHERE name = 'Colombia'")).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM loan WHERE legacy_application_id IS NOT NULL")).isEqualTo(3);
        // 'DataCredito' del legacy se resuelve contra el catálogo existente 'DATACREDITO'
        assertThat(count("SELECT COUNT(*) FROM credit_bureau WHERE code = 'DATACREDITO'")).isEqualTo(1);
    }

    @Test
    void mostRecentLegacyRowWinsForCustomerData() {
        runMigration();

        String phone = jdbc.queryForObject("SELECT phone FROM customer WHERE document_number = '52000111'", String.class);
        String employment = jdbc.queryForObject("""
                SELECT p.employment_type FROM customer_financial_profile p
                JOIN customer c ON c.id = p.customer_id WHERE c.document_number = '52000111'
                """, String.class);
        assertThat(phone).isEqualTo("3009999999");
        assertThat(employment).isEqualTo("EMPLOYED");
    }

    @Test
    void derivedBalanceMatchesLegacyOutstandingBalance() {
        runMigration();

        Map<String, Object> row = jdbc.queryForMap("""
                SELECT la.outstanding_balance AS legacy_balance,
                       l.principal_amount - COALESCE(SUM(p.principal_portion), 0) AS derived_balance
                FROM loan_application la
                JOIN loan l ON l.legacy_application_id = la.id
                LEFT JOIN payment p ON p.loan_id = l.id AND p.status = 'COMPLETED'
                WHERE la.customer_id_number = '52000111' AND la.loan_status = 'DISBURSED'
                GROUP BY la.outstanding_balance, l.principal_amount
                """);
        assertThat((BigDecimal) row.get("derived_balance")).isEqualByComparingTo((BigDecimal) row.get("legacy_balance"));
    }

    @Test
    void fraudChecksAndRiskReportsAreLinkedThroughKeysOnly() {
        runMigration();

        assertThat(count("""
                SELECT COUNT(*) FROM fraud_check f JOIN loan l ON l.id = f.loan_id
                WHERE l.legacy_application_id IS NOT NULL
                """)).isEqualTo(2);
        // Los préstamos migrados apuntan a un reporte del MISMO cliente (FK compuesta).
        assertThat(count("""
                SELECT COUNT(*) FROM loan l JOIN risk_report r ON r.id = l.risk_report_id
                WHERE l.legacy_application_id IS NOT NULL AND r.customer_id = l.customer_id
                """)).isEqualTo(2);
        assertThat(count("SELECT COUNT(*) FROM loan_status_history h JOIN loan l ON l.id = h.loan_id "
                + "WHERE l.legacy_application_id IS NOT NULL")).isEqualTo(3);
    }

    @Test
    void migrationIsIdempotent() {
        runMigration();
        runMigration();

        assertThat(count("SELECT COUNT(*) FROM customer WHERE document_number IN ('52000111', '80000222')")).isEqualTo(2);
        assertThat(count("SELECT COUNT(*) FROM loan WHERE legacy_application_id IS NOT NULL")).isEqualTo(3);
        assertThat(count("SELECT COUNT(*) FROM payment WHERE payment_type = 'LEGACY_ADJUSTMENT'")).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM risk_report WHERE source_reference LIKE 'LEGACY-%'")).isEqualTo(2);
    }
}
