package com.pragma.loans.domain.model;

import java.time.Instant;
import java.util.Objects;

/**
 * Resultado del motor antifraude para UNA solicitud. No copia datos del
 * cliente (id, email): se obtienen a través del préstamo.
 */
public record FraudCheck(
        Long id,
        Long loanId,
        FraudResult result,
        int score,
        String fraudType,
        String reason,
        Instant checkedAt) {

    public FraudCheck {
        Objects.requireNonNull(loanId, "loanId");
        Objects.requireNonNull(result, "result");
        Objects.requireNonNull(fraudType, "fraudType");
        Objects.requireNonNull(checkedAt, "checkedAt");
        if (score < 0 || score > 100) {
            throw new IllegalArgumentException("El score antifraude va de 0 a 100");
        }
    }
}
