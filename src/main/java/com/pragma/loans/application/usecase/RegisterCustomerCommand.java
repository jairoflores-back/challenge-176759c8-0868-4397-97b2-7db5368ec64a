package com.pragma.loans.application.usecase;

import com.pragma.loans.domain.model.Address;
import com.pragma.loans.domain.model.DocumentType;
import com.pragma.loans.domain.model.FinancialProfile;

public record RegisterCustomerCommand(
        DocumentType documentType,
        String documentNumber,
        String firstName,
        String lastName,
        String email,
        String phone,
        Address address,
        FinancialProfile financialProfile) {
}
