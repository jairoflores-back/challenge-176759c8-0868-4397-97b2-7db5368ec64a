package com.pragma.loans.domain.exception;

/** Una regla de negocio impide la operación (HTTP 422). */
public class BusinessRuleException extends RuntimeException {

    public BusinessRuleException(String message) {
        super(message);
    }
}
