package com.pragma.loans.infrastructure;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Valida, directamente en SQL, que el esquema creado por Flyway cumple las
 * formas normales y que la base de datos impide las anomalías del modelo
 * legacy. Cada prueba corre en una transacción que se revierte.
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class NormalizedSchemaIntegrationTest {

    @Autowired
    private JdbcTemplate jdbc;

    private long customer(String document, String email) {
        jdbc.update("""
                INSERT INTO customer (document_type, document_number, first_name, last_name, email,
                                      created_at, updated_at)
                VALUES ('CC', ?, 'Nombre', 'Apellido', ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, document, email);
        return jdbc.queryForObject("SELECT id FROM customer WHERE document_number = ?", Long.class, document);
    }

    private long loan(long customerId, Long agentId, String status) {
        jdbc.update("""
                INSERT INTO loan (customer_id, agent_id, principal_amount, term_months, annual_interest_rate,
                                  status, application_date, created_at, updated_at)
                VALUES (?, ?, 10000.00, 12, 0.1500, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, customerId, agentId, status);
        return jdbc.queryForObject("SELECT MAX(id) FROM loan WHERE customer_id = ?", Long.class, customerId);
    }

    private void payment(long loanId, String principal, String interest, String date) {
        jdbc.update("""
                INSERT INTO payment (loan_id, principal_portion, interest_portion, payment_date, payment_type,
                                     status, created_at)
                VALUES (?, ?, ?, CAST(? AS DATE), 'INSTALLMENT', 'COMPLETED', CURRENT_TIMESTAMP)
                """, loanId, new BigDecimal(principal), new BigDecimal(interest), date);
    }

    // ---------------------------------------------------------------- integridad

    @Test
    @DisplayName("FK: no se puede registrar un pago de un préstamo inexistente")
    void paymentRequiresExistingLoan() {
        assertThatThrownBy(() -> payment(999_999L, "500.00", "0.00", "2026-01-10"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("UNIQUE: el email identifica a un solo cliente")
    void emailIsUnique() {
        customer("1001", "juan.perez@correo.com");
        assertThatThrownBy(() -> customer("1002", "juan.perez@correo.com"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("UNIQUE: (tipo, número) de documento es clave candidata")
    void documentIsUnique() {
        customer("2001", "a@correo.com");
        assertThatThrownBy(() -> customer("2001", "b@correo.com"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("CHECK: monto, plazo, tasa y estado se validan en la base de datos")
    void checkConstraintsRejectInvalidData() {
        long c = customer("3001", "c@correo.com");
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO loan (customer_id, principal_amount, term_months, annual_interest_rate, status,
                                  application_date, created_at, updated_at)
                VALUES (?, -5, 12, 0.10, 'PENDING', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, c)).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> loan(c, null, "APROBADO"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO loan (customer_id, principal_amount, term_months, annual_interest_rate, status,
                                  application_date, created_at, updated_at)
                VALUES (?, 1000, 12, 15.0, 'PENDING', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, c)).isInstanceOf(DataIntegrityViolationException.class);
    }

    // ---------------------------------------------------------------- formas normales

    @Test
    @DisplayName("1FN: cada pago es una fila atómica; totales y saldo se calculan con SQL")
    void paymentsAreAtomicRows() {
        long l = loan(customer("4001", "d@correo.com"), null, "DISBURSED");
        payment(l, "777.58", "125.00", "2026-01-15");
        payment(l, "787.30", "115.28", "2026-02-15");
        payment(l, "797.14", "105.44", "2026-03-15");

        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM payment WHERE loan_id = ?", Integer.class, l);
        BigDecimal outstanding = jdbc.queryForObject("""
                SELECT l.principal_amount - COALESCE(SUM(p.principal_portion), 0)
                FROM loan l LEFT JOIN payment p ON p.loan_id = l.id AND p.status = 'COMPLETED'
                WHERE l.id = ? GROUP BY l.principal_amount
                """, BigDecimal.class, l);

        assertThat(count).isEqualTo(3);
        assertThat(outstanding).isEqualByComparingTo("7637.98");
    }

    @Test
    @DisplayName("2FN/3FN: los datos del cliente se guardan una vez aunque tenga varios préstamos")
    void customerDataIsStoredOnce() {
        long c = customer("5001", "ana@correo.com");
        loan(c, null, "APPROVED");
        loan(c, null, "PENDING");

        Integer customerRows = jdbc.queryForObject(
                "SELECT COUNT(*) FROM customer WHERE document_number = '5001'", Integer.class);
        assertThat(customerRows).isEqualTo(1);

        // Anomalía de actualización eliminada: un UPDATE de UNA fila se ve en todos sus préstamos.
        int updated = jdbc.update("UPDATE customer SET email = 'ana.nueva@correo.com' WHERE id = ?", c);
        List<String> emails = jdbc.queryForList(
                "SELECT cu.email FROM loan l JOIN customer cu ON cu.id = l.customer_id WHERE l.customer_id = ?",
                String.class, c);
        assertThat(updated).isEqualTo(1);
        assertThat(emails).hasSize(2).containsOnly("ana.nueva@correo.com");
    }

    @Test
    @DisplayName("3FN: renombrar una sucursal toca una fila y se refleja en todos los préstamos vía agente")
    void branchDependsOnlyOnItsKey() {
        jdbc.update("INSERT INTO branch (code, name) VALUES ('C001', 'Sucursal Centro')");
        long branchId = jdbc.queryForObject("SELECT id FROM branch WHERE code = 'C001'", Long.class);
        jdbc.update("INSERT INTO agent (employee_code, full_name, branch_id) VALUES ('E-1', 'Pedro Sánchez', ?)", branchId);
        long agentId = jdbc.queryForObject("SELECT id FROM agent WHERE employee_code = 'E-1'", Long.class);
        long c = customer("6001", "luis@correo.com");
        loan(c, agentId, "APPROVED");
        loan(c, agentId, "PENDING");

        int updated = jdbc.update("UPDATE branch SET name = 'Sucursal Centro Histórico' WHERE id = ?", branchId);
        List<String> names = jdbc.queryForList("""
                SELECT b.name FROM loan l
                JOIN agent a ON a.id = l.agent_id
                JOIN branch b ON b.id = a.branch_id
                WHERE l.customer_id = ?
                """, String.class, c);

        assertThat(updated).isEqualTo(1);
        assertThat(names).hasSize(2).containsOnly("Sucursal Centro Histórico");
    }

    @Test
    @DisplayName("3FN: loan no tiene columnas de cliente, agente, sucursal ni valores derivados")
    void loanHasNoTransitiveOrDerivedColumns() {
        List<String> columns = jdbc.queryForList("""
                SELECT LOWER(column_name) FROM information_schema.columns WHERE LOWER(table_name) = 'loan'
                """, String.class);
        assertThat(columns).doesNotContain("customer_email", "customer_first_name", "branch_id",
                "assigned_agent_name", "monthly_payment", "total_payment", "outstanding_balance",
                "next_payment_date", "payment_history", "fraud_check_status", "risk_bureau_name");
    }

    // ---------------------------------------------------------------- anomalías y consistencia

    @Test
    @DisplayName("Anomalía de eliminación: no se puede borrar un cliente con préstamos (RESTRICT)")
    void customerWithLoansCannotBeDeleted() {
        long c = customer("7001", "diego@correo.com");
        loan(c, null, "APPROVED");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM customer WHERE id = ?", c))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("Un cliente sin préstamos se borra junto con su perfil financiero (CASCADE del agregado)")
    void profileIsDeletedWithCustomer() {
        long c = customer("7002", "sofia@correo.com");
        jdbc.update("""
                INSERT INTO customer_financial_profile (customer_id, employment_type, monthly_income,
                                                        monthly_expenses, updated_at)
                VALUES (?, 'EMPLOYED', 5000000, 2000000, CURRENT_TIMESTAMP)
                """, c);
        jdbc.update("DELETE FROM customer WHERE id = ?", c);
        Integer profiles = jdbc.queryForObject(
                "SELECT COUNT(*) FROM customer_financial_profile WHERE customer_id = ?", Integer.class, c);
        assertThat(profiles).isZero();
    }

    @Test
    @DisplayName("FK compuesta: un préstamo no puede usar el reporte de buró de OTRO cliente")
    void riskReportMustBelongToLoanCustomer() {
        long owner = customer("8001", "owner@correo.com");
        long other = customer("8002", "other@correo.com");
        jdbc.update("""
                INSERT INTO risk_report (customer_id, bureau_id, source_reference, score, reported_at)
                VALUES (?, (SELECT id FROM credit_bureau WHERE code = 'DATACREDITO'), 'REF-8001', 720, CURRENT_TIMESTAMP)
                """, owner);
        long reportId = jdbc.queryForObject("SELECT id FROM risk_report WHERE source_reference = 'REF-8001'", Long.class);
        long otherLoan = loan(other, null, "PENDING");
        long ownerLoan = loan(owner, null, "PENDING");

        assertThat(jdbc.update("UPDATE loan SET risk_report_id = ? WHERE id = ?", reportId, ownerLoan)).isEqualTo(1);
        assertThatThrownBy(() -> jdbc.update("UPDATE loan SET risk_report_id = ? WHERE id = ?", reportId, otherLoan))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("Relaciones opcionales: préstamo sin agente devuelve agente/sucursal NULL con LEFT JOIN")
    void optionalAgentIsNullable() {
        long l = loan(customer("9001", "sin.agente@correo.com"), null, "PENDING");
        List<String> agentNames = jdbc.queryForList("""
                SELECT a.full_name FROM loan l LEFT JOIN agent a ON a.id = l.agent_id WHERE l.id = ?
                """, String.class, l);
        assertThat(agentNames).hasSize(1).containsNull();
    }
}
