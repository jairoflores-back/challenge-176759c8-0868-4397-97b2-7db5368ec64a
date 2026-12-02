package com.pragma.loans.infrastructure.rest.dto;

import java.time.Instant;
import java.util.List;

public record ErrorResponse(int status, String error, String message, List<String> details, Instant timestamp) {
}
