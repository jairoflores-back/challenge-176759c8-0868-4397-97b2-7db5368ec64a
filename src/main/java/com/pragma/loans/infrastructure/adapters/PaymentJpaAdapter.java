package com.pragma.loans.infrastructure.adapters;

import com.pragma.loans.domain.model.Payment;
import com.pragma.loans.domain.model.PaymentStatus;
import com.pragma.loans.domain.model.PaymentType;
import com.pragma.loans.domain.ports.PaymentRepositoryPort;
import com.pragma.loans.infrastructure.entities.PaymentEntity;
import com.pragma.loans.infrastructure.repositories.JpaPaymentRepository;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;

@Component
public class PaymentJpaAdapter implements PaymentRepositoryPort {

    private final JpaPaymentRepository paymentRepository;

    public PaymentJpaAdapter(JpaPaymentRepository paymentRepository) {
        this.paymentRepository = paymentRepository;
    }

    @Override
    public Payment save(Payment payment) {
        PaymentEntity saved = paymentRepository.save(new PaymentEntity(payment.loanId(), payment.principalPortion(),
                payment.interestPortion(), payment.paymentDate(), payment.type().name(), payment.status().name()));
        return toDomain(saved);
    }

    @Override
    public BigDecimal sumCompletedPrincipalByLoanId(Long loanId) {
        return paymentRepository.sumCompletedPrincipal(loanId);
    }

    @Override
    public List<Payment> findByLoanId(Long loanId) {
        return paymentRepository.findByLoanIdOrderByPaymentDateAscIdAsc(loanId).stream()
                .map(PaymentJpaAdapter::toDomain)
                .toList();
    }

    private static Payment toDomain(PaymentEntity e) {
        return new Payment(e.getId(), e.getLoanId(), e.getPrincipalPortion(), e.getInterestPortion(),
                e.getPaymentDate(), PaymentType.valueOf(e.getPaymentType()), PaymentStatus.valueOf(e.getStatus()));
    }
}
