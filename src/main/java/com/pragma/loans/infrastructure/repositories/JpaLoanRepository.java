package com.pragma.loans.infrastructure.repositories;

import com.pragma.loans.infrastructure.entities.LoanEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface JpaLoanRepository extends JpaRepository<LoanEntity, Long> {

    /** SELECT ... FOR UPDATE: serializa pagos/evaluaciones sobre el mismo préstamo. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from LoanEntity l where l.id = :id")
    Optional<LoanEntity> findByIdForUpdate(@Param("id") Long id);

    /** Usa idx_loan_customer_date. */
    List<LoanEntity> findByCustomerIdOrderByApplicationDateDesc(Long customerId);

    /** Usa idx_loan_status_date. */
    List<LoanEntity> findByStatusOrderByApplicationDateAsc(String status, Pageable pageable);
}
