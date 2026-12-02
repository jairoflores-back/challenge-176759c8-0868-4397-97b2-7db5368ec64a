package com.pragma.loans.infrastructure.adapters;

import com.pragma.loans.domain.exception.ResourceNotFoundException;
import com.pragma.loans.domain.model.Loan;
import com.pragma.loans.domain.model.LoanStatus;
import com.pragma.loans.domain.model.LoanStatusChange;
import com.pragma.loans.domain.ports.LoanRepositoryPort;
import com.pragma.loans.infrastructure.entities.LoanEntity;
import com.pragma.loans.infrastructure.entities.LoanStatusHistoryEntity;
import com.pragma.loans.infrastructure.repositories.JpaAgentRepository;
import com.pragma.loans.infrastructure.repositories.JpaLoanRepository;
import com.pragma.loans.infrastructure.repositories.JpaLoanStatusHistoryRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

@Component
public class LoanJpaAdapter implements LoanRepositoryPort {

    private final JpaLoanRepository loanRepository;
    private final JpaLoanStatusHistoryRepository historyRepository;
    private final JpaAgentRepository agentRepository;

    public LoanJpaAdapter(JpaLoanRepository loanRepository,
                          JpaLoanStatusHistoryRepository historyRepository,
                          JpaAgentRepository agentRepository) {
        this.loanRepository = loanRepository;
        this.historyRepository = historyRepository;
        this.agentRepository = agentRepository;
    }

    @Override
    public Loan save(Loan loan) {
        LoanEntity entity = loan.id() == null
                ? new LoanEntity()
                : loanRepository.findById(loan.id())
                        .orElseThrow(() -> new ResourceNotFoundException("Préstamo", loan.id()));
        entity.setCustomerId(loan.customerId());
        entity.setAgentId(loan.agentId());
        entity.setRiskReportId(loan.riskReportId());
        entity.setPrincipalAmount(loan.principalAmount());
        entity.setTermMonths(loan.termMonths());
        entity.setAnnualInterestRate(loan.annualInterestRate());
        entity.setPurpose(loan.purpose());
        entity.setStatus(loan.status().name());
        entity.setApplicationDate(loan.applicationDate());
        entity.setApprovalDate(loan.approvalDate());
        entity.setDisbursementDate(loan.disbursementDate());
        return toDomain(loanRepository.saveAndFlush(entity));
    }

    @Override
    public Optional<Loan> findById(Long id) {
        return loanRepository.findById(id).map(LoanJpaAdapter::toDomain);
    }

    @Override
    public Optional<Loan> findByIdForUpdate(Long id) {
        return loanRepository.findByIdForUpdate(id).map(LoanJpaAdapter::toDomain);
    }

    @Override
    public List<Loan> findByCustomerId(Long customerId) {
        return loanRepository.findByCustomerIdOrderByApplicationDateDesc(customerId).stream()
                .map(LoanJpaAdapter::toDomain)
                .toList();
    }

    @Override
    public List<Loan> findByStatus(LoanStatus status, int limit) {
        return loanRepository.findByStatusOrderByApplicationDateAsc(status.name(), PageRequest.of(0, limit)).stream()
                .map(LoanJpaAdapter::toDomain)
                .toList();
    }

    @Override
    public boolean agentExists(Long agentId) {
        return agentRepository.existsById(agentId);
    }

    @Override
    public void recordStatusChange(LoanStatusChange change) {
        historyRepository.save(new LoanStatusHistoryEntity(change.loanId(),
                change.fromStatus() == null ? null : change.fromStatus().name(),
                change.toStatus().name(), change.reason(), change.changedAt()));
    }

    @Override
    public List<LoanStatusChange> findStatusHistory(Long loanId) {
        return historyRepository.findByLoanIdOrderByChangedAtAscIdAsc(loanId).stream()
                .map(h -> new LoanStatusChange(h.getLoanId(),
                        h.getFromStatus() == null ? null : LoanStatus.valueOf(h.getFromStatus()),
                        LoanStatus.valueOf(h.getToStatus()), h.getReason(), h.getChangedAt()))
                .toList();
    }

    private static Loan toDomain(LoanEntity e) {
        return new Loan(e.getId(), e.getCustomerId(), e.getAgentId(), e.getRiskReportId(), e.getPrincipalAmount(),
                e.getTermMonths(), e.getAnnualInterestRate(), e.getPurpose(), LoanStatus.valueOf(e.getStatus()),
                e.getApplicationDate(), e.getApprovalDate(), e.getDisbursementDate(), e.getVersion());
    }
}
