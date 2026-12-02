package com.pragma.loans.domain.model;

import com.pragma.loans.domain.exception.BusinessRuleException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LoanTest {

    private static final Instant NOW = Instant.parse("2026-01-15T10:00:00Z");

    private Loan loan(String principal, int term, String rate) {
        return Loan.apply(1L, null, new BigDecimal(principal), term, new BigDecimal(rate), "Libre inversión", NOW);
    }

    @Test
    void monthlyInstallmentFollowsFrenchAmortization() {
        // 10.000 a 12 meses, 15% anual -> r = 1,25% mensual -> cuota 902,58
        assertThat(loan("10000.00", 12, "0.1500").monthlyInstallment()).isEqualByComparingTo("902.58");
    }

    @Test
    void zeroRateSplitsPrincipalEvenly() {
        assertThat(loan("10000.00", 12, "0.0000").monthlyInstallment()).isEqualByComparingTo("833.33");
    }

    @Test
    void totalPayableIsDerivedNotStored() {
        Loan loan = loan("10000.00", 12, "0.1500");
        assertThat(loan.totalPayable()).isEqualByComparingTo("10830.96");
    }

    @Test
    void newApplicationStartsPending() {
        assertThat(loan("5000.00", 6, "0.1200").status()).isEqualTo(LoanStatus.PENDING);
    }

    @Test
    void approvalSetsApprovalDate() {
        Loan approved = loan("5000.00", 6, "0.1200").transitionTo(LoanStatus.APPROVED, NOW);
        assertThat(approved.status()).isEqualTo(LoanStatus.APPROVED);
        assertThat(approved.approvalDate()).isEqualTo(NOW);
    }

    @Test
    void invalidTransitionIsRejected() {
        Loan pending = loan("5000.00", 6, "0.1200");
        assertThatThrownBy(() -> pending.transitionTo(LoanStatus.DISBURSED, NOW))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("PENDING a DISBURSED");
    }

    @Test
    void rejectsInvalidAttributes() {
        assertThatThrownBy(() -> loan("0", 12, "0.10")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> loan("1000", 0, "0.10")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> loan("1000", 12, "1.5")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void riskLevelIsDerivedFromScore() {
        assertThat(RiskLevel.fromScore(720)).isEqualTo(RiskLevel.LOW);
        assertThat(RiskLevel.fromScore(650)).isEqualTo(RiskLevel.MEDIUM);
        assertThat(RiskLevel.fromScore(540)).isEqualTo(RiskLevel.HIGH);
    }
}
