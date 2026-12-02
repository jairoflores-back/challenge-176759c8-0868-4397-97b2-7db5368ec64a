package com.pragma.loans.domain.exception;

/** El recurso ya existe según una de sus claves naturales (HTTP 409). */
public class DuplicateResourceException extends RuntimeException {

    public DuplicateResourceException(String message) {
        super(message);
    }
}
