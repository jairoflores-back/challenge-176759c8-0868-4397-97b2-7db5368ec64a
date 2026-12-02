package com.pragma.loans.infrastructure.rest;

import com.pragma.loans.application.usecase.LoanUseCase;
import com.pragma.loans.domain.exception.BusinessRuleException;
import com.pragma.loans.domain.model.Loan;
import com.pragma.loans.domain.model.LoanStatus;
import com.pragma.loans.infrastructure.rest.dto.LoanDetailsResponse;
import com.pragma.loans.infrastructure.rest.dto.LoanRequest;
import com.pragma.loans.infrastructure.rest.dto.LoanResponse;
import com.pragma.loans.infrastructure.rest.dto.PaymentRequest;
import com.pragma.loans.infrastructure.rest.dto.StatusChangeResponse;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/loans")
public class LoanController {

    private final LoanUseCase loanUseCase;
    private final Clock clock;

    public LoanController(LoanUseCase loanUseCase, Clock clock) {
        this.loanUseCase = loanUseCase;
        this.clock = clock;
    }

    @PostMapping
    public ResponseEntity<LoanResponse> apply(@Valid @RequestBody LoanRequest request) {
        Loan loan = loanUseCase.apply(RestMapper.toCommand(request));
        return ResponseEntity
                .created(ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}").buildAndExpand(loan.id()).toUri())
                .body(RestMapper.toResponse(loan));
    }

    @GetMapping("/{id}")
    public LoanDetailsResponse get(@PathVariable Long id) {
        return RestMapper.toResponse(loanUseCase.getDetails(id));
    }

    @GetMapping
    public List<LoanResponse> search(@RequestParam(required = false) Long customerId,
                                     @RequestParam(required = false) LoanStatus status) {
        if ((customerId == null) == (status == null)) {
            throw new BusinessRuleException("Indique exactamente un filtro: customerId o status");
        }
        List<Loan> loans = customerId != null ? loanUseCase.findByCustomer(customerId) : loanUseCase.findByStatus(status);
        return loans.stream().map(RestMapper::toResponse).toList();
    }

    @PostMapping("/{id}/evaluation")
    public LoanDetailsResponse evaluate(@PathVariable Long id) {
        return RestMapper.toResponse(loanUseCase.evaluate(id));
    }

    @PostMapping("/{id}/disbursement")
    public LoanResponse disburse(@PathVariable Long id) {
        return RestMapper.toResponse(loanUseCase.disburse(id));
    }

    @PostMapping("/{id}/payments")
    public LoanDetailsResponse pay(@PathVariable Long id, @Valid @RequestBody PaymentRequest request) {
        LocalDate date = request.paymentDate() != null ? request.paymentDate() : LocalDate.now(clock);
        return RestMapper.toResponse(loanUseCase.registerPayment(id, request.amount(), date));
    }

    @GetMapping("/{id}/status-history")
    public List<StatusChangeResponse> history(@PathVariable Long id) {
        return loanUseCase.statusHistory(id).stream().map(RestMapper::toResponse).toList();
    }
}
