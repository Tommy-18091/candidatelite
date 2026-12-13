package com.candidatelite.dispatcher;

import java.util.Map;

import com.candidatelite.exception.ErrorBody;

/**
 * What a controller returns: an HTTP status and a body that is serialised to JSON.
 * Success bodies are wrapped as {"data": ...}; errors use {@link ErrorBody}.
 */
public record ApiResponse(int status, Object body) {

    public static ApiResponse ok(Object data) {
        return new ApiResponse(200, Map.of("data", data));
    }

    public static ApiResponse created(Object data) {
        return new ApiResponse(201, Map.of("data", data));
    }

    public static ApiResponse noContent() {
        return new ApiResponse(204, null);
    }

    public static ApiResponse error(int status, String code, String message, Map<String, String> fields) {
        return new ApiResponse(status, ErrorBody.of(code, message, fields));
    }
}
