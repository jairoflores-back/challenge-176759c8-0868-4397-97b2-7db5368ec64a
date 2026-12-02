package com.pragma.loans.infrastructure.rest.dto;

import com.pragma.loans.domain.model.LoanStatus;

import java.time.Instant;

public record StatusChangeResponse(LoanStatus fromStatus, LoanStatus toStatus, String reason, Instant changedAt) {
}
