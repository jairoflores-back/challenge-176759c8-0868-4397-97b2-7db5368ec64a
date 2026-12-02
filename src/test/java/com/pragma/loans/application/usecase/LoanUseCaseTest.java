package com.pragma.loans.application.usecase;

import com.pragma.loans.domain.exception.BusinessRuleException;
import com.pragma.loans.domain.model.Customer;
import com.pragma.loans.domain.model.DocumentType;
import com.pragma.loans.domain.model.EmploymentType;
import com.pragma.loans.domain.model.FinancialProfile;
import com.pragma.loans.domain.model.FraudCheck;
import com.pragma.loans.domain.model.FraudResult;
import com.pragma.loans.domain.model.Loan;
import com.pragma.loans.domain.model.LoanStatus;
import com.pragma.loans.domain.model.LoanStatusChange;
import com.pragma.loans.domain.model.Payment;
import com.pragma.loans.domain.model.RiskReport;
import com.pragma.loans.domain.ports.CreditBureauPort;
import com.pragma.loans.domain.ports.CustomerRepositoryPort;
import com.pragma.loans.domain.ports.FraudCheckRepositoryPort;
import com.pragma.loans.domain.ports.FraudEnginePort;
import com.pragma.loans.domain.ports.LoanRepositoryPort;
import com.pragma.loans.domain.ports.PaymentRepositoryPort;
import com.pragma.loans.domain.ports.RiskReportRepositoryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LoanUseCaseTest {

    private static final Instant NOW = Instant.parse("2026-03-01T12:00:00Z");

    @Mock
    private LoanRepositoryPort loanRepository;
    @Mock
    private CustomerRepositoryPort customerRepository;
    @Mock
    private PaymentRepositoryPort paymentRepository;
    @Mock
    private FraudCheckRepositoryPort fraudCheckRepository;
    @Mock
    private RiskReportRepositoryPort riskReportRepository;
    @Mock
    private FraudEnginePort fraudEngine;
    @Mock
    private CreditBureauPort creditBureau;

    private LoanUseCase useCase;
    private Customer customer;

    @BeforeEach
    void setUp() {
        useCase = new LoanUseCase(loanRepository, customerRepository, paymentRepository, fraudCheckRepository,
                riskReportRepository, fraudEngine, creditBureau, Clock.fixed(NOW, ZoneOffset.UTC));
        customer = new Customer(10L, DocumentType.CC, "1020304050", "Ana", "Martínez", "ana@correo.com",
                "3001234567", null,
                new FinancialProfile(EmploymentType.EMPLOYED, "Pragma", "Dev", 3,
                        new BigDecimal("8000000"), new BigDecimal("3000000")),
                NOW.minus(Duration.ofDays(400)));
    }

    private Loan pendingLoan() {
        return new Loan(1L, 10L, null, null, new BigDecimal("10000000.00"), 24, new BigDecimal("0.1800"),
                "Vehículo", LoanStatus.PENDING, NOW.minus(Duration.ofHours(1)), null, null, 0L);
    }

    private RiskReport report(int score, Instant reportedAt) {
        return new RiskReport(77L, 10L, "DATACREDITO", "REF-1", score, "ok", reportedAt);
    }

    private void stubEvaluation(Loan loan, FraudResult fraudResult) {
        when(loanRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(loan));
        when(customerRepository.findById(10L)).thenReturn(Optional.of(customer));
        when(fraudEngine.evaluate(any(), any(), any()))
                .thenReturn(new FraudCheck(null, 1L, fraudResult, 10, "NONE", "test", NOW));
        when(fraudCheckRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(loanRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(paymentRepository.sumCompletedPrincipalByLoanId(1L)).thenReturn(BigDecimal.ZERO);
    }

    @Test
    void reusesValidBureauReportInsteadOfQueryingAgain() {
        stubEvaluation(pendingLoan(), FraudResult.APPROVED);
        when(riskReportRepository.findLatestByCustomerId(10L))
                .thenReturn(Optional.of(report(760, NOW.minus(Duration.ofDays(5)))));

        LoanDetails details = useCase.evaluate(1L);

        verify(creditBureau, never()).requestReport(any());
        assertThat(details.loan().status()).isEqualTo(LoanStatus.APPROVED);
        assertThat(details.loan().riskReportId()).isEqualTo(77L);
    }

    @Test
    void queriesBureauWhenLatestReportExpired() {
        stubEvaluation(pendingLoan(), FraudResult.APPROVED);
        when(riskReportRepository.findLatestByCustomerId(10L))
                .thenReturn(Optional.of(report(760, NOW.minus(Duration.ofDays(31)))));
        RiskReport fresh = report(720, NOW);
        when(creditBureau.requestReport(customer)).thenReturn(fresh);
        when(riskReportRepository.save(fresh)).thenReturn(fresh);

        useCase.evaluate(1L);

        verify(creditBureau).requestReport(customer);
    }

    @Test
    void fraudRejectionRejectsTheLoanAndRecordsHistory() {
        stubEvaluation(pendingLoan(), FraudResult.REJECTED);
        when(riskReportRepository.findLatestByCustomerId(10L)).thenReturn(Optional.of(report(760, NOW)));

        LoanDetails details = useCase.evaluate(1L);

        assertThat(details.loan().status()).isEqualTo(LoanStatus.REJECTED);
        ArgumentCaptor<LoanStatusChange> change = ArgumentCaptor.forClass(LoanStatusChange.class);
        verify(loanRepository).recordStatusChange(change.capture());
        assertThat(change.getValue().fromStatus()).isEqualTo(LoanStatus.PENDING);
        assertThat(change.getValue().toStatus()).isEqualTo(LoanStatus.REJECTED);
    }

    @Test
    void highBureauRiskRejectsTheLoan() {
        stubEvaluation(pendingLoan(), FraudResult.APPROVED);
        when(riskReportRepository.findLatestByCustomerId(10L)).thenReturn(Optional.of(report(520, NOW)));

        assertThat(useCase.evaluate(1L).loan().status()).isEqualTo(LoanStatus.REJECTED);
    }

    @Test
    void manualReviewFromFraudEngineSendsLoanToReview() {
        stubEvaluation(pendingLoan(), FraudResult.MANUAL_REVIEW);
        when(riskReportRepository.findLatestByCustomerId(10L)).thenReturn(Optional.of(report(760, NOW)));

        assertThat(useCase.evaluate(1L).loan().status()).isEqualTo(LoanStatus.UNDER_REVIEW);
    }

    @Test
    void cannotEvaluateLoanTwice() {
        Loan approved = pendingLoan().transitionTo(LoanStatus.APPROVED, NOW);
        when(loanRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(approved));

        assertThatThrownBy(() -> useCase.evaluate(1L)).isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void paymentCoversInterestFirstThenPrincipal() {
        Loan disbursed = new Loan(1L, 10L, null, 77L, new BigDecimal("10000.00"), 12, new BigDecimal("0.1200"),
                "x", LoanStatus.DISBURSED, NOW, NOW, NOW, 3L);
        when(loanRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(disbursed));
        when(paymentRepository.sumCompletedPrincipalByLoanId(1L)).thenReturn(BigDecimal.ZERO);
        when(fraudCheckRepository.findLatestByLoanId(1L)).thenReturn(Optional.empty());
        when(riskReportRepository.findById(77L)).thenReturn(Optional.empty());

        LoanDetails details = useCase.registerPayment(1L, new BigDecimal("888.49"), LocalDate.of(2026, 3, 1));

        ArgumentCaptor<Payment> payment = ArgumentCaptor.forClass(Payment.class);
        verify(paymentRepository).save(payment.capture());
        // interés del periodo: 10.000 x 1% = 100,00
        assertThat(payment.getValue().interestPortion()).isEqualByComparingTo("100.00");
        assertThat(payment.getValue().principalPortion()).isEqualByComparingTo("788.49");
        assertThat(details.outstandingPrincipal()).isEqualByComparingTo("9211.51");
    }

    @Test
    void finalPaymentMarksLoanPaidOff() {
        Loan disbursed = new Loan(1L, 10L, null, null, new BigDecimal("1000.00"), 12, new BigDecimal("0.1200"),
                "x", LoanStatus.DISBURSED, NOW, NOW, NOW, 3L);
        when(loanRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(disbursed));
        when(paymentRepository.sumCompletedPrincipalByLoanId(1L)).thenReturn(new BigDecimal("900.00"));
        when(loanRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(fraudCheckRepository.findLatestByLoanId(1L)).thenReturn(Optional.empty());

        // saldo 100,00 + interés 1,00
        LoanDetails details = useCase.registerPayment(1L, new BigDecimal("101.00"), LocalDate.of(2026, 3, 1));

        assertThat(details.outstandingPrincipal()).isEqualByComparingTo("0");
        assertThat(details.loan().status()).isEqualTo(LoanStatus.PAID_OFF);
    }

    @Test
    void overpaymentIsRejected() {
        Loan disbursed = new Loan(1L, 10L, null, null, new BigDecimal("1000.00"), 12, new BigDecimal("0.1200"),
                "x", LoanStatus.DISBURSED, NOW, NOW, NOW, 3L);
        when(loanRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(disbursed));
        when(paymentRepository.sumCompletedPrincipalByLoanId(1L)).thenReturn(new BigDecimal("900.00"));

        assertThatThrownBy(() -> useCase.registerPayment(1L, new BigDecimal("101.01"), LocalDate.of(2026, 3, 1)))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("101.00");
    }
}
