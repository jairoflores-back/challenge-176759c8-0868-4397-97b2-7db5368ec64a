package com.pragma.loans.domain.ports;

import com.pragma.loans.domain.model.Loan;
import com.pragma.loans.domain.model.LoanStatus;
import com.pragma.loans.domain.model.LoanStatusChange;

import java.util.List;
import java.util.Optional;

public interface LoanRepositoryPort {

    Loan save(Loan loan);

    Optional<Loan> findById(Long id);

    /** Bloquea la fila del préstamo hasta el fin de la transacción (pagos y evaluación concurrentes). */
    Optional<Loan> findByIdForUpdate(Long id);

    List<Loan> findByCustomerId(Long customerId);

    List<Loan> findByStatus(LoanStatus status, int limit);

    boolean agentExists(Long agentId);

    void recordStatusChange(LoanStatusChange change);

    List<LoanStatusChange> findStatusHistory(Long loanId);
}
