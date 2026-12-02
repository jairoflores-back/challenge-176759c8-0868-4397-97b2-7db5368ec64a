package com.pragma.loans.domain.ports;

import com.pragma.loans.domain.model.RiskReport;

import java.util.Optional;

public interface RiskReportRepositoryPort {

    RiskReport save(RiskReport riskReport);

    Optional<RiskReport> findById(Long id);

    Optional<RiskReport> findLatestByCustomerId(Long customerId);
}
