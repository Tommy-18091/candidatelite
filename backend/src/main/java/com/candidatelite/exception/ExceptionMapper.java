package com.candidatelite.exception;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.candidatelite.dispatcher.ApiResponse;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException;

/**
 * Centralised exception handling: turns any exception thrown below the dispatcher into
 * the standard JSON error. Unexpected exceptions are logged with their stack trace
 * (server side only) and returned as a generic 500.
 */
public final class ExceptionMapper {

    private static final Logger LOG = LoggerFactory.getLogger(ExceptionMapper.class);

    private ExceptionMapper() {
    }

    public static ApiResponse toResponse(Throwable t) {
        if (t instanceof ApiException e) {
            if (e.status() >= 500) {
                LOG.error("Request failed: {}", e.getMessage(), e);
            } else {
                LOG.info("Request rejected: {} {} - {}{}", e.status(), e.code(), e.getMessage(),
                        e.fieldErrors() == null || e.fieldErrors().isEmpty() ? "" : " fields=" + e.fieldErrors().keySet());
            }
            return ApiResponse.error(e.status(), e.code(), e.getMessage(), e.fieldErrors());
        }
        if (t instanceof UnrecognizedPropertyException e) {
            LOG.warn("Malformed request: unknown JSON field '{}'", e.getPropertyName());
            return ApiResponse.error(400, "MALFORMED_REQUEST",
                    "Unknown field '" + e.getPropertyName() + "'", null);
        }
        if (t instanceof JsonProcessingException) {
            // the parser message can quote the body (e.g. a password), so it is not logged
            LOG.warn("Malformed request: body is not valid JSON");
            return ApiResponse.error(400, "MALFORMED_REQUEST", "Request body is not valid JSON", null);
        }
        if (t instanceof UnknownTenantException) {
            LOG.warn("Unknown tenant: {}", t.getMessage());
            return ApiResponse.error(403, "TENANT_ACCESS_DENIED", "Organization is not available", null);
        }
        LOG.error("Unexpected error", t);
        return ApiResponse.error(500, "INTERNAL_ERROR", "An unexpected error occurred", null);
    }
}
