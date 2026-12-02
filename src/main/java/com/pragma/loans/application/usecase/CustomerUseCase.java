package com.pragma.loans.application.usecase;

import com.pragma.loans.domain.exception.DuplicateResourceException;
import com.pragma.loans.domain.exception.ResourceNotFoundException;
import com.pragma.loans.domain.model.Address;
import com.pragma.loans.domain.model.Customer;
import com.pragma.loans.domain.ports.CustomerRepositoryPort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

@Service
public class CustomerUseCase {

    private final CustomerRepositoryPort customerRepository;
    private final Clock clock;

    public CustomerUseCase(CustomerRepositoryPort customerRepository, Clock clock) {
        this.customerRepository = customerRepository;
        this.clock = clock;
    }

    /**
     * Registra un cliente una única vez. Las verificaciones previas dan un
     * mensaje claro; las restricciones UNIQUE de la base de datos son la
     * garantía final ante registros concurrentes.
     */
    @Transactional
    public Customer register(RegisterCustomerCommand command) {
        if (customerRepository.existsByDocument(command.documentType(), command.documentNumber().trim())) {
            throw new DuplicateResourceException("Ya existe un cliente con documento "
                    + command.documentType() + " " + command.documentNumber());
        }
        ensureEmailAvailable(command.email(), null);
        Customer customer = Customer.register(command.documentType(), command.documentNumber(),
                command.firstName(), command.lastName(), command.email(), command.phone(),
                command.address(), command.financialProfile(), clock.instant());
        return customerRepository.save(customer);
    }

    @Transactional(readOnly = true)
    public Customer getById(Long customerId) {
        return customerRepository.findById(customerId)
                .orElseThrow(() -> new ResourceNotFoundException("Cliente", customerId));
    }

    /**
     * Cambiar el contacto toca UNA fila; en el modelo legacy había que
     * actualizar cada solicitud del cliente (anomalía de actualización).
     */
    @Transactional
    public Customer updateContact(Long customerId, String email, String phone, Address address) {
        Customer current = getById(customerId);
        ensureEmailAvailable(email, customerId);
        return customerRepository.save(current.withContact(email, phone, address));
    }

    private void ensureEmailAvailable(String email, Long customerId) {
        if (customerRepository.existsByEmailForOtherCustomer(email.trim().toLowerCase(), customerId)) {
            throw new DuplicateResourceException("El email ya está registrado por otro cliente");
        }
    }
}
