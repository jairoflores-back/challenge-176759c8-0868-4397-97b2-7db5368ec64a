package com.pragma.loans.infrastructure.repositories;

import com.pragma.loans.infrastructure.entities.FraudCheckEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface JpaFraudCheckRepository extends JpaRepository<FraudCheckEntity, Long> {

    /** Usa idx_fraud_check_loan_date. */
    Optional<FraudCheckEntity> findFirstByLoanIdOrderByCheckedAtDescIdDesc(Long loanId);
}
