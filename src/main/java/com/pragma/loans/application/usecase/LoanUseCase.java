package com.pragma.loans.application.usecase;

import com.pragma.loans.domain.exception.BusinessRuleException;
import com.pragma.loans.domain.exception.ResourceNotFoundException;
import com.pragma.loans.domain.model.Customer;
import com.pragma.loans.domain.model.FinancialProfile;
import com.pragma.loans.domain.model.FraudCheck;
import com.pragma.loans.domain.model.FraudResult;
import com.pragma.loans.domain.model.Loan;
import com.pragma.loans.domain.model.LoanStatus;
import com.pragma.loans.domain.model.LoanStatusChange;
import com.pragma.loans.domain.model.Payment;
import com.pragma.loans.domain.model.PaymentStatus;
import com.pragma.loans.domain.model.PaymentType;
import com.pragma.loans.domain.model.RiskLevel;
import com.pragma.loans.domain.model.RiskReport;
import com.pragma.loans.domain.ports.CreditBureauPort;
import com.pragma.loans.domain.ports.CustomerRepositoryPort;
import com.pragma.loans.domain.ports.FraudCheckRepositoryPort;
import com.pragma.loans.domain.ports.FraudEnginePort;
import com.pragma.loans.domain.ports.LoanRepositoryPort;
import com.pragma.loans.domain.ports.PaymentRepositoryPort;
import com.pragma.loans.domain.ports.RiskReportRepositoryPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Orquesta el ciclo de vida de la solicitud entre el originador (este
 * servicio), el buró de riesgos y el motor antifraude.
 */
@Service
public class LoanUseCase {

    static final Duration RISK_REPORT_MAX_AGE = Duration.ofDays(30);
    static final BigDecimal MAX_INSTALLMENT_TO_DISPOSABLE_INCOME = new BigDecimal("0.40");
    private static final int MAX_LIST_SIZE = 100;

    private static final Logger log = LoggerFactory.getLogger(LoanUseCase.class);

    private final LoanRepositoryPort loanRepository;
    private final CustomerRepositoryPort customerRepository;
    private final PaymentRepositoryPort paymentRepository;
    private final FraudCheckRepositoryPort fraudCheckRepository;
    private final RiskReportRepositoryPort riskReportRepository;
    private final FraudEnginePort fraudEngine;
    private final CreditBureauPort creditBureau;
    private final Clock clock;

    public LoanUseCase(LoanRepositoryPort loanRepository,
                       CustomerRepositoryPort customerRepository,
                       PaymentRepositoryPort paymentRepository,
                       FraudCheckRepositoryPort fraudCheckRepository,
                       RiskReportRepositoryPort riskReportRepository,
                       FraudEnginePort fraudEngine,
                       CreditBureauPort creditBureau,
                       Clock clock) {
        this.loanRepository = loanRepository;
        this.customerRepository = customerRepository;
        this.paymentRepository = paymentRepository;
        this.fraudCheckRepository = fraudCheckRepository;
        this.riskReportRepository = riskReportRepository;
        this.fraudEngine = fraudEngine;
        this.creditBureau = creditBureau;
        this.clock = clock;
    }

    @Transactional
    public Loan apply(ApplyForLoanCommand command) {
        if (customerRepository.findById(command.customerId()).isEmpty()) {
            throw new ResourceNotFoundException("Cliente", command.customerId());
        }
        if (command.agentId() != null && !loanRepository.agentExists(command.agentId())) {
            throw new ResourceNotFoundException("Agente", command.agentId());
        }
        Instant now = clock.instant();
        Loan loan = loanRepository.save(Loan.apply(command.customerId(), command.agentId(),
                command.principalAmount(), command.termMonths(), command.annualInterestRate(),
                command.purpose(), now));
        loanRepository.recordStatusChange(
                new LoanStatusChange(loan.id(), null, LoanStatus.PENDING, "Solicitud registrada", now));
        log.info("Solicitud {} registrada para cliente {}", loan.id(), loan.customerId());
        return loan;
    }

    /**
     * Consulta (o reutiliza) el reporte del buró, ejecuta el motor
     * antifraude y decide. La fila del préstamo se bloquea para que dos
     * evaluaciones concurrentes no decidan dos veces.
     */
    @Transactional
    public LoanDetails evaluate(Long loanId) {
        Loan loan = lockLoan(loanId);
        if (loan.status() != LoanStatus.PENDING) {
            throw new BusinessRuleException("Solo se evalúan solicitudes PENDING; estado actual: " + loan.status());
        }
        Customer customer = customerRepository.findById(loan.customerId())
                .orElseThrow(() -> new ResourceNotFoundException("Cliente", loan.customerId()));
        Instant now = clock.instant();

        RiskReport report = riskReportRepository.findLatestByCustomerId(customer.id())
                .filter(existing -> existing.isValidAt(now, RISK_REPORT_MAX_AGE))
                .orElseGet(() -> riskReportRepository.save(creditBureau.requestReport(customer)));

        FraudCheck fraudCheck = fraudCheckRepository.save(fraudEngine.evaluate(loan, customer, report));

        Decision decision = decide(loan, customer, report, fraudCheck);
        Loan decided = changeStatus(loan.withRiskReport(report.id()), decision.status(), decision.reason(), now);
        log.info("Solicitud {} evaluada: {} ({})", loanId, decision.status(), decision.reason());
        return toDetails(decided, outstandingPrincipal(decided), fraudCheck, report);
    }

    @Transactional
    public Loan disburse(Long loanId) {
        Loan loan = lockLoan(loanId);
        return changeStatus(loan, LoanStatus.DISBURSED, "Desembolso realizado", clock.instant());
    }

    /**
     * Registra un pago: primero cubre el interés del periodo sobre el saldo
     * vigente y el resto amortiza capital. El saldo no se almacena; se
     * deriva de los pagos.
     */
    @Transactional
    public LoanDetails registerPayment(Long loanId, BigDecimal amount, LocalDate paymentDate) {
        if (amount == null || amount.signum() <= 0) {
            throw new BusinessRuleException("El monto del pago debe ser positivo");
        }
        Loan loan = lockLoan(loanId);
        if (loan.status() != LoanStatus.DISBURSED) {
            throw new BusinessRuleException("Solo se reciben pagos de préstamos desembolsados; estado: " + loan.status());
        }
        BigDecimal outstanding = outstandingPrincipal(loan);
        BigDecimal interestDue = outstanding.multiply(loan.monthlyRate()).setScale(2, RoundingMode.HALF_EVEN);
        BigDecimal maxPayable = outstanding.add(interestDue);
        if (amount.compareTo(maxPayable) > 0) {
            throw new BusinessRuleException("El pago excede el saldo pendiente; máximo permitido: " + maxPayable);
        }
        BigDecimal interestPortion = amount.min(interestDue);
        BigDecimal principalPortion = amount.subtract(interestPortion);
        paymentRepository.save(new Payment(null, loanId, principalPortion, interestPortion, paymentDate,
                PaymentType.INSTALLMENT, PaymentStatus.COMPLETED));

        BigDecimal newOutstanding = outstanding.subtract(principalPortion);
        Loan current = loan;
        if (newOutstanding.signum() == 0) {
            current = changeStatus(loan, LoanStatus.PAID_OFF, "Saldo cancelado", clock.instant());
        }
        return toDetails(current, newOutstanding, fraudCheckRepository.findLatestByLoanId(loanId).orElse(null),
                riskReportOf(current));
    }

    @Transactional(readOnly = true)
    public LoanDetails getDetails(Long loanId) {
        Loan loan = loanRepository.findById(loanId)
                .orElseThrow(() -> new ResourceNotFoundException("Préstamo", loanId));
        return toDetails(loan, outstandingPrincipal(loan),
                fraudCheckRepository.findLatestByLoanId(loanId).orElse(null), riskReportOf(loan));
    }

    @Transactional(readOnly = true)
    public List<Loan> findByCustomer(Long customerId) {
        return loanRepository.findByCustomerId(customerId);
    }

    @Transactional(readOnly = true)
    public List<Loan> findByStatus(LoanStatus status) {
        return loanRepository.findByStatus(status, MAX_LIST_SIZE);
    }

    @Transactional(readOnly = true)
    public List<LoanStatusChange> statusHistory(Long loanId) {
        if (loanRepository.findById(loanId).isEmpty()) {
            throw new ResourceNotFoundException("Préstamo", loanId);
        }
        return loanRepository.findStatusHistory(loanId);
    }

    private Decision decide(Loan loan, Customer customer, RiskReport report, FraudCheck fraudCheck) {
        if (fraudCheck.result() == FraudResult.REJECTED) {
            return new Decision(LoanStatus.REJECTED, "Rechazada por el motor antifraude: " + fraudCheck.fraudType());
        }
        if (report.riskLevel() == RiskLevel.HIGH) {
            return new Decision(LoanStatus.REJECTED, "Riesgo alto según buró (score " + report.score() + ")");
        }
        FinancialProfile profile = customer.financialProfile();
        if (profile == null) {
            return new Decision(LoanStatus.UNDER_REVIEW, "Cliente sin perfil financiero: requiere análisis manual");
        }
        BigDecimal capacity = profile.disposableIncome().multiply(MAX_INSTALLMENT_TO_DISPOSABLE_INCOME);
        if (loan.monthlyInstallment().compareTo(capacity) > 0) {
            return new Decision(LoanStatus.REJECTED, "La cuota supera el 40% del ingreso disponible");
        }
        if (fraudCheck.result() == FraudResult.MANUAL_REVIEW) {
            return new Decision(LoanStatus.UNDER_REVIEW, "El motor antifraude solicita revisión manual");
        }
        return new Decision(LoanStatus.APPROVED, "Aprobada automáticamente");
    }

    private Loan changeStatus(Loan loan, LoanStatus target, String reason, Instant now) {
        Loan saved = loanRepository.save(loan.transitionTo(target, now));
        loanRepository.recordStatusChange(new LoanStatusChange(saved.id(), loan.status(), target, reason, now));
        return saved;
    }

    private Loan lockLoan(Long loanId) {
        return loanRepository.findByIdForUpdate(loanId)
                .orElseThrow(() -> new ResourceNotFoundException("Préstamo", loanId));
    }

    private BigDecimal outstandingPrincipal(Loan loan) {
        return loan.principalAmount().subtract(paymentRepository.sumCompletedPrincipalByLoanId(loan.id()));
    }

    private RiskReport riskReportOf(Loan loan) {
        return loan.riskReportId() == null ? null : riskReportRepository.findById(loan.riskReportId()).orElse(null);
    }

    private LoanDetails toDetails(Loan loan, BigDecimal outstanding, FraudCheck fraudCheck, RiskReport report) {
        return new LoanDetails(loan, loan.monthlyInstallment(), outstanding, fraudCheck, report);
    }

    private record Decision(LoanStatus status, String reason) {
    }
}
