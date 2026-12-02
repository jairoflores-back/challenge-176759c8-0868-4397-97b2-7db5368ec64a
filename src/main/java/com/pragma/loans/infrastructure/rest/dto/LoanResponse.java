package com.pragma.loans.infrastructure.rest.dto;

import com.pragma.loans.domain.model.LoanStatus;

import java.math.BigDecimal;
import java.time.Instant;

public record LoanResponse(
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
        Instant disbursementDate) {
}
