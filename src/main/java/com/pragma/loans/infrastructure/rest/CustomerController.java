package com.pragma.loans.infrastructure.rest;

import com.pragma.loans.application.usecase.CustomerUseCase;
import com.pragma.loans.domain.model.Customer;
import com.pragma.loans.infrastructure.rest.dto.CustomerRequest;
import com.pragma.loans.infrastructure.rest.dto.CustomerResponse;
import com.pragma.loans.infrastructure.rest.dto.UpdateContactRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/customers")
public class CustomerController {

    private final CustomerUseCase customerUseCase;

    public CustomerController(CustomerUseCase customerUseCase) {
        this.customerUseCase = customerUseCase;
    }

    @PostMapping
    public ResponseEntity<CustomerResponse> register(@Valid @RequestBody CustomerRequest request) {
        Customer customer = customerUseCase.register(RestMapper.toCommand(request));
        return ResponseEntity
                .created(ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}").buildAndExpand(customer.id()).toUri())
                .body(RestMapper.toResponse(customer));
    }

    @GetMapping("/{id}")
    public CustomerResponse get(@PathVariable Long id) {
        return RestMapper.toResponse(customerUseCase.getById(id));
    }

    @PutMapping("/{id}/contact")
    public CustomerResponse updateContact(@PathVariable Long id, @Valid @RequestBody UpdateContactRequest request) {
        return RestMapper.toResponse(customerUseCase.updateContact(id, request.email(), request.phone(),
                RestMapper.toAddress(request.address())));
    }
}
