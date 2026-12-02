package com.pragma.loans.domain.ports;

import com.pragma.loans.domain.model.Customer;
import com.pragma.loans.domain.model.DocumentType;

import java.util.Optional;

public interface CustomerRepositoryPort {

    Customer save(Customer customer);

    Optional<Customer> findById(Long id);

    boolean existsByDocument(DocumentType documentType, String documentNumber);

    boolean existsByEmailForOtherCustomer(String email, Long excludedCustomerId);
}
