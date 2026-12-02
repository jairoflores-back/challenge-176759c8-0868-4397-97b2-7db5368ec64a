package com.pragma.loans.infrastructure.rest.dto;

import com.pragma.loans.domain.model.DocumentType;

import java.time.Instant;

public record CustomerResponse(
        Long id,
        DocumentType documentType,
        String documentNumber,
        String firstName,
        String lastName,
        String email,
        String phone,
        AddressDto address,
        FinancialProfileDto financialProfile,
        Instant createdAt) {
}
