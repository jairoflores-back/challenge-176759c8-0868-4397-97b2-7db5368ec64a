package com.pragma.loans.infrastructure.repositories;

import com.pragma.loans.infrastructure.entities.LoanStatusHistoryEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface JpaLoanStatusHistoryRepository extends JpaRepository<LoanStatusHistoryEntity, Long> {

    List<LoanStatusHistoryEntity> findByLoanIdOrderByChangedAtAscIdAsc(Long loanId);
}
