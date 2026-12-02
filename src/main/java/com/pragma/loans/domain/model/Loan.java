package com.pragma.loans.domain.model;

import com.pragma.loans.domain.exception.BusinessRuleException;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Objects;

/**
 * Solicitud de préstamo. Solo guarda hechos propios de la solicitud y las
 * claves de cliente, agente y reporte de riesgo. La cuota mensual y el total
 * a pagar se DERIVAN de (principal, plazo, tasa); no se almacenan.
 */
public record Loan(
        Long id,
        Long customerId,
        Long agentId,
        Long riskReportId,
        BigDecimal principalAmount,
        int termMonths,
        BigDecimal annualInterestRate,
        String purpose,
        LoanStatus status,
        Instant applicationDate,
        Instant approvalDate,
        Instant disbursementDate,
        Long version) {

    private static final MathContext MC = MathContext.DECIMAL64;
    private static final BigDecimal TWELVE = BigDecimal.valueOf(12);

    public Loan {
        Objects.requireNonNull(customerId, "customerId");
        Objects.requireNonNull(principalAmount, "principalAmount");
        Objects.requireNonNull(annualInterestRate, "annualInterestRate");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(applicationDate, "applicationDate");
        if (principalAmount.signum() <= 0) {
            throw new IllegalArgumentException("El monto debe ser positivo");
        }
        if (termMonths < 1 || termMonths > 360) {
            throw new IllegalArgumentException("El plazo debe estar entre 1 y 360 meses");
        }
        if (annualInterestRate.signum() < 0 || annualInterestRate.compareTo(BigDecimal.ONE) >= 0) {
            throw new IllegalArgumentException("La tasa anual se expresa como fracción en [0, 1)");
        }
    }

    public static Loan apply(Long customerId, Long agentId, BigDecimal principalAmount, int termMonths,
                             BigDecimal annualInterestRate, String purpose, Instant now) {
        return new Loan(null, customerId, agentId, null, principalAmount, termMonths, annualInterestRate,
                purpose, LoanStatus.PENDING, now, null, null, null);
    }

    public BigDecimal monthlyRate() {
        return annualInterestRate.divide(TWELVE, MC);
    }

    /** Cuota fija mensual (sistema francés): P·r / (1 − (1 + r)^−n). */
    public BigDecimal monthlyInstallment() {
        BigDecimal r = monthlyRate();
        if (r.signum() == 0) {
            return principalAmount.divide(BigDecimal.valueOf(termMonths), 2, RoundingMode.HALF_EVEN);
        }
        BigDecimal growth = BigDecimal.ONE.add(r).pow(termMonths, MC);
        BigDecimal discount = BigDecimal.ONE.subtract(BigDecimal.ONE.divide(growth, MC));
        return principalAmount.multiply(r, MC).divide(discount, MC).setScale(2, RoundingMode.HALF_EVEN);
    }

    public BigDecimal totalPayable() {
        return monthlyInstallment().multiply(BigDecimal.valueOf(termMonths));
    }

    public Loan transitionTo(LoanStatus target, Instant now) {
        if (!status.canTransitionTo(target)) {
            throw new BusinessRuleException("Transición inválida de " + status + " a " + target);
        }
        Instant approval = target == LoanStatus.APPROVED ? now : approvalDate;
        Instant disbursement = target == LoanStatus.DISBURSED ? now : disbursementDate;
        return new Loan(id, customerId, agentId, riskReportId, principalAmount, termMonths, annualInterestRate,
                purpose, target, applicationDate, approval, disbursement, version);
    }

    public Loan withRiskReport(Long newRiskReportId) {
        return new Loan(id, customerId, agentId, newRiskReportId, principalAmount, termMonths, annualInterestRate,
                purpose, status, applicationDate, approvalDate, disbursementDate, version);
    }
}
