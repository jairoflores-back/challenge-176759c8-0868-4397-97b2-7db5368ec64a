package com.pragma.loans.domain.model;

import java.util.EnumSet;
import java.util.Set;

/** Ciclo de vida de una solicitud de préstamo con sus transiciones válidas. */
public enum LoanStatus {
    PENDING,
    UNDER_REVIEW,
    APPROVED,
    REJECTED,
    DISBURSED,
    PAID_OFF,
    CANCELLED;

    public Set<LoanStatus> allowedTransitions() {
        return switch (this) {
            case PENDING -> EnumSet.of(UNDER_REVIEW, APPROVED, REJECTED, CANCELLED);
            case UNDER_REVIEW -> EnumSet.of(APPROVED, REJECTED, CANCELLED);
            case APPROVED -> EnumSet.of(DISBURSED, CANCELLED);
            case DISBURSED -> EnumSet.of(PAID_OFF);
            case REJECTED, PAID_OFF, CANCELLED -> EnumSet.noneOf(LoanStatus.class);
        };
    }

    public boolean canTransitionTo(LoanStatus target) {
        return allowedTransitions().contains(target);
    }
}
