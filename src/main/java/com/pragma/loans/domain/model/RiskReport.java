package com.pragma.loans.domain.model;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * Reporte del buró sobre un cliente en un momento dado. Se reutiliza entre
 * solicitudes mientras siga vigente.
 */
public record RiskReport(
        Long id,
        Long customerId,
        String bureauCode,
        String sourceReference,
        int score,
        String details,
        Instant reportedAt) {

    public RiskReport {
        Objects.requireNonNull(customerId, "customerId");
        Objects.requireNonNull(bureauCode, "bureauCode");
        Objects.requireNonNull(sourceReference, "sourceReference");
        Objects.requireNonNull(reportedAt, "reportedAt");
        if (score < 300 || score > 850) {
            throw new IllegalArgumentException("El score del buró va de 300 a 850");
        }
    }

    public RiskLevel riskLevel() {
        return RiskLevel.fromScore(score);
    }

    public boolean isValidAt(Instant now, Duration maxAge) {
        return !reportedAt.isBefore(now.minus(maxAge));
    }
}
