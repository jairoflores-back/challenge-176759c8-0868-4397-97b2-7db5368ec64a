package com.pragma.loans.domain.ports;

import com.pragma.loans.domain.model.Customer;
import com.pragma.loans.domain.model.RiskReport;

/** Buró de riesgos (actor externo). Devuelve un reporte aún no persistido. */
public interface CreditBureauPort {

    RiskReport requestReport(Customer customer);
}
