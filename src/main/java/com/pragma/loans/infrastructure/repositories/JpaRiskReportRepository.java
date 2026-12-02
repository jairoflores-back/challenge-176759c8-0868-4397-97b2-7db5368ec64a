package com.pragma.loans.infrastructure.repositories;

import com.pragma.loans.infrastructure.entities.RiskReportEntity;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface JpaRiskReportRepository extends JpaRepository<RiskReportEntity, Long> {

    /** Usa idx_risk_report_customer_date. */
    @EntityGraph(attributePaths = "bureau")
    Optional<RiskReportEntity> findFirstByCustomerIdOrderByReportedAtDescIdDesc(Long customerId);

    @EntityGraph(attributePaths = "bureau")
    Optional<RiskReportEntity> findWithBureauById(Long id);
}
