package com.candidatelite.dispatcher;

import java.io.IOException;
import java.util.Map;
import java.util.UUID;

import com.candidatelite.config.Json;
import com.candidatelite.exception.ApiException;
import com.candidatelite.security.RequestContext;
import com.candidatelite.tenant.TenantContext;
import com.fasterxml.jackson.databind.JsonMappingException;

import jakarta.servlet.http.HttpServletRequest;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The request as controllers see it: path parameters, query parameters,
 * the raw JSON body and the underlying servlet request (for session access).
 * User and tenant come from the verified request/tenant context, never from the client.
 */
public final class ApiRequest {

    private static final Logger LOG = LoggerFactory.getLogger(ApiRequest.class);

    private final HttpServletRequest servletRequest;
    private final Map<String, String> pathParams;
    private final String body;

    public ApiRequest(HttpServletRequest servletRequest,
                      Map<String, String> pathParams, String body) {
        this.servletRequest = servletRequest;
        this.pathParams = Map.copyOf(pathParams);
        this.body = body;
    }

    public HttpServletRequest servletRequest() {
        return servletRequest;
    }

    public String pathParam(String name) {
        return pathParams.get(name);
    }

    public String queryParam(String name) {
        return servletRequest.getParameter(name);
    }

    public int intQueryParam(String name, int defaultValue, int min, int max) {
        String raw = queryParam(name);
        if (raw == null || raw.isBlank()) {
            return defaultValue;
        }
        try {
            int value = Integer.parseInt(raw.trim());
            if (value < min || value > max) {
                throw new NumberFormatException();
            }
            return value;
        } catch (NumberFormatException e) {
            LOG.debug("Query parameter {} is out of range or not a number", name);
            throw ApiException.validation(Map.of(name, "Must be a number between " + min + " and " + max));
        }
    }

    /** Parses the JSON body into the given type; unknown fields and bad JSON become 400. */
    public <T> T bodyAs(Class<T> type) throws IOException {
        if (body == null || body.isBlank()) {
            throw ApiException.badRequest("MALFORMED_REQUEST", "Request body is required");
        }
        try {
            return Json.MAPPER.readValue(body, type);
        } catch (JsonMappingException e) {
            LOG.debug("Request body does not map to {}", type.getSimpleName());
            if (e.getCause() instanceof ApiException api) {
                throw api;
            }
            throw e;
        }
    }

    public UUID userId() {
        return RequestContext.require().userId();
    }

    public UUID tenantId() {
        return TenantContext.require().tenantId();
    }
}
