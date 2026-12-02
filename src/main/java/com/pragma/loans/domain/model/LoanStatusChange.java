package com.pragma.loans.domain.model;

import java.time.Instant;

/** Una transición de estado de un préstamo (historial, una fila por cambio). */
public record LoanStatusChange(Long loanId, LoanStatus fromStatus, LoanStatus toStatus, String reason, Instant changedAt) {
}
