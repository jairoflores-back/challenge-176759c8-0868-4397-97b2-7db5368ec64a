package com.pragma.loans.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

/**
 * Un pago es una fila (1FN). Se guardan las porciones de capital e interés;
 * el monto total es derivado.
 */
public record Payment(
        Long id,
        Long loanId,
        BigDecimal principalPortion,
        BigDecimal interestPortion,
        LocalDate paymentDate,
        PaymentType type,
        PaymentStatus status) {

    public Payment {
        Objects.requireNonNull(loanId, "loanId");
        Objects.requireNonNull(principalPortion, "principalPortion");
        Objects.requireNonNull(interestPortion, "interestPortion");
        Objects.requireNonNull(paymentDate, "paymentDate");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(status, "status");
        if (principalPortion.signum() < 0 || interestPortion.signum() < 0
                || principalPortion.add(interestPortion).signum() == 0) {
            throw new IllegalArgumentException("Las porciones del pago deben ser no negativas y sumar más de cero");
        }
    }

    public BigDecimal amount() {
        return principalPortion.add(interestPortion);
    }
}
