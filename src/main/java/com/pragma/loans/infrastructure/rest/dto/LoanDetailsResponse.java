package com.pragma.loans.infrastructure.rest.dto;

import com.pragma.loans.domain.model.FraudResult;
import com.pragma.loans.domain.model.RiskLevel;

import java.math.BigDecimal;
import java.time.Instant;

/** Incluye valores derivados (cuota, total, saldo) calculados al consultar. */
public record LoanDetailsResponse(
        LoanResponse loan,
        BigDecimal monthlyInstallment,
        BigDecimal totalPayable,
        BigDecimal outstandingPrincipal,
        FraudCheckView fraudCheck,
        RiskReportView riskReport) {

    public record FraudCheckView(FraudResult result, int score, String fraudType, String reason, Instant checkedAt) {
    }

    public record RiskReportView(Long id, String bureauCode, int score, RiskLevel riskLevel, Instant reportedAt) {
    }
}
