package com.pragma.loans.domain.model;

import java.math.BigDecimal;
import java.util.Objects;

public record FinancialProfile(
        EmploymentType employmentType,
        String companyName,
        String jobTitle,
        Integer yearsAtJob,
        BigDecimal monthlyIncome,
        BigDecimal monthlyExpenses) {

    public FinancialProfile {
        Objects.requireNonNull(employmentType, "employmentType");
        Objects.requireNonNull(monthlyIncome, "monthlyIncome");
        Objects.requireNonNull(monthlyExpenses, "monthlyExpenses");
        if (monthlyIncome.signum() < 0 || monthlyExpenses.signum() < 0) {
            throw new IllegalArgumentException("Ingresos y gastos no pueden ser negativos");
        }
        if (yearsAtJob != null && yearsAtJob < 0) {
            throw new IllegalArgumentException("La antigüedad laboral no puede ser negativa");
        }
    }

    public BigDecimal disposableIncome() {
        return monthlyIncome.subtract(monthlyExpenses);
    }
}
