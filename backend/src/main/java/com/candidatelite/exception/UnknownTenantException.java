package com.candidatelite.exception;

/** Raised when no registered tenant database matches a tenant id. Never falls back. */
public class UnknownTenantException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public UnknownTenantException(String message) {
        super(message);
    }
}
