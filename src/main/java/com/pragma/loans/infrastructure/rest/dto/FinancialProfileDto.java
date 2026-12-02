package com.pragma.loans.infrastructure.rest.dto;

import com.pragma.loans.domain.model.EmploymentType;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record FinancialProfileDto(
        @NotNull EmploymentType employmentType,
        @Size(max = 200) String companyName,
        @Size(max = 100) String jobTitle,
        @PositiveOrZero Integer yearsAtJob,
        @NotNull @PositiveOrZero @Digits(integer = 13, fraction = 2) BigDecimal monthlyIncome,
        @NotNull @PositiveOrZero @Digits(integer = 13, fraction = 2) BigDecimal monthlyExpenses) {
}
