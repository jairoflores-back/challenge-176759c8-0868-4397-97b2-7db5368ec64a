package com.pragma.loans.domain.model;

import java.time.Instant;
import java.util.Objects;

/**
 * Cliente. Se registra una sola vez y lo referencian todas sus solicitudes.
 * No contiene credit score: ese dato pertenece a cada reporte del buró.
 */
public record Customer(
        Long id,
        DocumentType documentType,
        String documentNumber,
        String firstName,
        String lastName,
        String email,
        String phone,
        Address address,
        FinancialProfile financialProfile,
        Instant createdAt) {

    public Customer {
        Objects.requireNonNull(documentType, "documentType");
        requireText(documentNumber, "documentNumber");
        requireText(firstName, "firstName");
        requireText(lastName, "lastName");
        requireText(email, "email");
        email = email.trim().toLowerCase();
    }

    public static Customer register(DocumentType documentType, String documentNumber, String firstName,
                                    String lastName, String email, String phone, Address address,
                                    FinancialProfile financialProfile, Instant now) {
        return new Customer(null, documentType, documentNumber.trim(), firstName.trim(), lastName.trim(),
                email, phone, address, financialProfile, now);
    }

    public Customer withContact(String newEmail, String newPhone, Address newAddress) {
        return new Customer(id, documentType, documentNumber, firstName, lastName,
                newEmail, newPhone, newAddress, financialProfile, createdAt);
    }

    public String fullName() {
        return firstName + " " + lastName;
    }

    private static void requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " es obligatorio");
        }
    }
}
