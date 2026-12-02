package com.pragma.loans.infrastructure.repositories;

import com.pragma.loans.infrastructure.entities.PaymentEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;

public interface JpaPaymentRepository extends JpaRepository<PaymentEntity, Long> {

    /** Usa idx_payment_loan_status. */
    @Query("""
            select coalesce(sum(p.principalPortion), 0) from PaymentEntity p
            where p.loanId = :loanId and p.status = 'COMPLETED'
            """)
    BigDecimal sumCompletedPrincipal(@Param("loanId") Long loanId);

    List<PaymentEntity> findByLoanIdOrderByPaymentDateAscIdAsc(Long loanId);
}
