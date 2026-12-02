package com.pragma.loans.infrastructure.rest.dto;

import com.pragma.loans.domain.model.DocumentType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CustomerRequest(
        @NotNull DocumentType documentType,
        @NotBlank @Size(max = 30) String documentNumber,
        @NotBlank @Size(max = 100) String firstName,
        @NotBlank @Size(max = 100) String lastName,
        @NotBlank @Email @Size(max = 255) String email,
        @Pattern(regexp = "^\\+?[0-9]{7,15}$") String phone,
        @Valid AddressDto address,
        @Valid FinancialProfileDto financialProfile) {
}
