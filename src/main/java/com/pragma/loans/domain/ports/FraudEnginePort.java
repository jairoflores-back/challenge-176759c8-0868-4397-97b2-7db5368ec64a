package com.pragma.loans.domain.ports;

import com.pragma.loans.domain.model.Customer;
import com.pragma.loans.domain.model.FraudCheck;
import com.pragma.loans.domain.model.Loan;
import com.pragma.loans.domain.model.RiskReport;

/** Motor antifraude (actor externo). Devuelve un resultado aún no persistido. */
public interface FraudEnginePort {

    FraudCheck evaluate(Loan loan, Customer customer, RiskReport riskReport);
}
