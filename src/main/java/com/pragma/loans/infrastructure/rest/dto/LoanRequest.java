package com.pragma.loans.infrastructure.rest.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record LoanRequest(
        @NotNull Long customerId,
        Long agentId,
        @NotNull @DecimalMin("0.01") @Digits(integer = 13, fraction = 2) BigDecimal principalAmount,
        @Min(1) @Max(360) int termMonths,
        @NotNull @DecimalMin("0.0") @DecimalMax(value = "1.0", inclusive = false) @Digits(integer = 1, fraction = 4)
        BigDecimal annualInterestRate,
        @Size(max = 100) String purpose) {
}
