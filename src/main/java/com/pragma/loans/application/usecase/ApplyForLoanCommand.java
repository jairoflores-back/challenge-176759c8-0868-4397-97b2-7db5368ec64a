package com.pragma.loans.application.usecase;

import java.math.BigDecimal;

public record ApplyForLoanCommand(
        Long customerId,
        Long agentId,
        BigDecimal principalAmount,
        int termMonths,
        BigDecimal annualInterestRate,
        String purpose) {
}
