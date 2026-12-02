package com.pragma.loans.domain.ports;

import com.pragma.loans.domain.model.Payment;

import java.math.BigDecimal;
import java.util.List;

public interface PaymentRepositoryPort {

    Payment save(Payment payment);

    /** Capital amortizado: SUM(principal_portion) de los pagos COMPLETED. */
    BigDecimal sumCompletedPrincipalByLoanId(Long loanId);

    List<Payment> findByLoanId(Long loanId);
}
