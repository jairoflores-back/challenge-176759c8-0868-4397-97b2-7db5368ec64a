package com.pragma.loans.infrastructure.adapters;

import com.pragma.loans.domain.model.FraudCheck;
import com.pragma.loans.domain.model.FraudResult;
import com.pragma.loans.domain.ports.FraudCheckRepositoryPort;
import com.pragma.loans.infrastructure.entities.FraudCheckEntity;
import com.pragma.loans.infrastructure.repositories.JpaFraudCheckRepository;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
public class FraudCheckJpaAdapter implements FraudCheckRepositoryPort {

    private final JpaFraudCheckRepository fraudCheckRepository;

    public FraudCheckJpaAdapter(JpaFraudCheckRepository fraudCheckRepository) {
        this.fraudCheckRepository = fraudCheckRepository;
    }

    @Override
    public FraudCheck save(FraudCheck fraudCheck) {
        FraudCheckEntity saved = fraudCheckRepository.save(new FraudCheckEntity(fraudCheck.loanId(),
                fraudCheck.result().name(), fraudCheck.score(), fraudCheck.fraudType(), fraudCheck.reason(),
                fraudCheck.checkedAt()));
        return toDomain(saved);
    }

    @Override
    public Optional<FraudCheck> findLatestByLoanId(Long loanId) {
        return fraudCheckRepository.findFirstByLoanIdOrderByCheckedAtDescIdDesc(loanId)
                .map(FraudCheckJpaAdapter::toDomain);
    }

    private static FraudCheck toDomain(FraudCheckEntity e) {
        return new FraudCheck(e.getId(), e.getLoanId(), FraudResult.valueOf(e.getResult()), e.getScore(),
                e.getFraudType(), e.getReason(), e.getCheckedAt());
    }
}
