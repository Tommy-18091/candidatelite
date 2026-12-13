package com.candidatelite.exception;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import com.candidatelite.config.Json;

import jakarta.servlet.http.HttpServletResponse;

/** Writes the standard JSON error from servlet filters (which run before Camel). */
public final class ErrorResponseWriter {

    private ErrorResponseWriter() {
    }

    public static void write(HttpServletResponse response, int status, String code, String message)
            throws IOException {
        write(response, status, code, message, Map.of());
    }

    public static void write(HttpServletResponse response, int status, String code, String message,
                             Map<String, String> fields) throws IOException {
        if (response.isCommitted()) {
            return;
        }
        response.resetBuffer();
        response.setStatus(status);
        response.setContentType("application/json");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setHeader("Cache-Control", "no-store");
        Json.MAPPER.writeValue(response.getOutputStream(), ErrorBody.of(code, message, fields));
    }

    public static void write(HttpServletResponse response, ApiException e) throws IOException {
        write(response, e.status(), e.code(), e.getMessage(), e.fieldErrors());
    }
}
