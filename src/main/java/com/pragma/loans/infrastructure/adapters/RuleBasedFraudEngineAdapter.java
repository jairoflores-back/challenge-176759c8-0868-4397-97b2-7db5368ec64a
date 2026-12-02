package com.pragma.loans.infrastructure.adapters;

import com.pragma.loans.domain.model.Customer;
import com.pragma.loans.domain.model.FinancialProfile;
import com.pragma.loans.domain.model.FraudCheck;
import com.pragma.loans.domain.model.FraudResult;
import com.pragma.loans.domain.model.Loan;
import com.pragma.loans.domain.model.RiskReport;
import com.pragma.loans.domain.ports.FraudEnginePort;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Motor antifraude basado en reglas ponderadas. Cada regla que se activa
 * suma puntos; el tipo de fraude reportado es el de la regla de mayor peso.
 */
@Component
public class RuleBasedFraudEngineAdapter implements FraudEnginePort {

    static final int REJECT_THRESHOLD = 70;
    static final int REVIEW_THRESHOLD = 40;
    private static final Set<String> DISPOSABLE_EMAIL_DOMAINS =
            Set.of("mailinator.com", "tempmail.com", "10minutemail.com", "guerrillamail.com", "yopmail.com");
    private static final BigDecimal MAX_PRINCIPAL_TO_MONTHLY_INCOME = BigDecimal.valueOf(20);
    private static final int LOW_BUREAU_SCORE = 450;

    private final Clock clock;

    public RuleBasedFraudEngineAdapter(Clock clock) {
        this.clock = clock;
    }

    @Override
    public FraudCheck evaluate(Loan loan, Customer customer, RiskReport riskReport) {
        List<Signal> signals = new ArrayList<>();
        String domain = customer.email().substring(customer.email().indexOf('@') + 1);
        if (DISPOSABLE_EMAIL_DOMAINS.contains(domain)) {
            signals.add(new Signal("DISPOSABLE_EMAIL", 70));
        }
        FinancialProfile profile = customer.financialProfile();
        if (profile == null) {
            signals.add(new Signal("MISSING_FINANCIAL_PROFILE", 20));
        } else if (loan.principalAmount().compareTo(profile.monthlyIncome().multiply(MAX_PRINCIPAL_TO_MONTHLY_INCOME)) > 0) {
            signals.add(new Signal("INCOME_INCONSISTENCY", 40));
        }
        if (riskReport.score() < LOW_BUREAU_SCORE) {
            signals.add(new Signal("LOW_BUREAU_SCORE", 20));
        }

        int score = Math.min(100, signals.stream().mapToInt(Signal::weight).sum());
        FraudResult result = score >= REJECT_THRESHOLD ? FraudResult.REJECTED
                : score >= REVIEW_THRESHOLD ? FraudResult.MANUAL_REVIEW
                : FraudResult.APPROVED;
        String fraudType = signals.stream()
                .max(Comparator.comparingInt(Signal::weight))
                .map(Signal::name)
                .orElse("NONE");
        String reason = signals.isEmpty()
                ? "Sin indicadores de fraude"
                : signals.stream().map(Signal::name).collect(Collectors.joining(", "));
        return new FraudCheck(null, loan.id(), result, score, fraudType, reason, clock.instant());
    }

    private record Signal(String name, int weight) {
    }
}
