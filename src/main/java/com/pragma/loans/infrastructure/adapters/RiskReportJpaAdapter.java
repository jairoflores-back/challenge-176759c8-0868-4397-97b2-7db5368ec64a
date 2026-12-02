package com.pragma.loans.infrastructure.adapters;

import com.pragma.loans.domain.model.RiskReport;
import com.pragma.loans.domain.ports.RiskReportRepositoryPort;
import com.pragma.loans.infrastructure.entities.CreditBureauEntity;
import com.pragma.loans.infrastructure.entities.RiskReportEntity;
import com.pragma.loans.infrastructure.repositories.JpaCreditBureauRepository;
import com.pragma.loans.infrastructure.repositories.JpaRiskReportRepository;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
public class RiskReportJpaAdapter implements RiskReportRepositoryPort {

    private final JpaRiskReportRepository riskReportRepository;
    private final JpaCreditBureauRepository bureauRepository;

    public RiskReportJpaAdapter(JpaRiskReportRepository riskReportRepository,
                                JpaCreditBureauRepository bureauRepository) {
        this.riskReportRepository = riskReportRepository;
        this.bureauRepository = bureauRepository;
    }

    @Override
    public RiskReport save(RiskReport report) {
        CreditBureauEntity bureau = bureauRepository.findByCode(report.bureauCode())
                .orElseThrow(() -> new IllegalStateException("Buró no registrado en catálogo: " + report.bureauCode()));
        RiskReportEntity saved = riskReportRepository.save(new RiskReportEntity(report.customerId(), bureau,
                report.sourceReference(), report.score(), report.details(), report.reportedAt()));
        return toDomain(saved);
    }

    @Override
    public Optional<RiskReport> findById(Long id) {
        return riskReportRepository.findWithBureauById(id).map(RiskReportJpaAdapter::toDomain);
    }

    @Override
    public Optional<RiskReport> findLatestByCustomerId(Long customerId) {
        return riskReportRepository.findFirstByCustomerIdOrderByReportedAtDescIdDesc(customerId)
                .map(RiskReportJpaAdapter::toDomain);
    }

    private static RiskReport toDomain(RiskReportEntity e) {
        return new RiskReport(e.getId(), e.getCustomerId(), e.getBureau().getCode(), e.getSourceReference(),
                e.getScore(), e.getDetails(), e.getReportedAt());
    }
}
