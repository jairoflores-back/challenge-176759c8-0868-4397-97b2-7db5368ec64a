package com.pragma.loans.application.usecase;

import com.pragma.loans.domain.model.FraudCheck;
import com.pragma.loans.domain.model.Loan;
import com.pragma.loans.domain.model.RiskReport;

import java.math.BigDecimal;

/**
 * Vista de lectura de un préstamo. Los valores derivados (cuota, saldo) se
 * calculan al consultar; latestFraudCheck y riskReport pueden ser null.
 */
public record LoanDetails(
        Loan loan,
        BigDecimal monthlyInstallment,
        BigDecimal outstandingPrincipal,
        FraudCheck latestFraudCheck,
        RiskReport riskReport) {
}
