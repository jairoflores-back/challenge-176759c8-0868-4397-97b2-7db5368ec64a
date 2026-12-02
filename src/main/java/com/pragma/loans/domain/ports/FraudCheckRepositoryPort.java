package com.pragma.loans.domain.ports;

import com.pragma.loans.domain.model.FraudCheck;

import java.util.Optional;

public interface FraudCheckRepositoryPort {

    FraudCheck save(FraudCheck fraudCheck);

    Optional<FraudCheck> findLatestByLoanId(Long loanId);
}
