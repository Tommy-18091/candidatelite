package com.candidatelite.exception;

import java.util.LinkedHashMap;
import java.util.Map;

import com.candidatelite.security.RequestContext;

/** Builds the one JSON error shape used by every layer: {"error":{code,message,fields?,requestId}}. */
public final class ErrorBody {

    private ErrorBody() {
    }

    public static Map<String, Object> of(String code, String message, Map<String, String> fields) {
        Map<String, Object> error = new LinkedHashMap<>();
        error.put("code", code);
        error.put("message", message);
        if (fields != null && !fields.isEmpty()) {
            error.put("fields", fields);
        }
        error.put("requestId", RequestContext.currentRequestId());
        return Map.of("error", error);
    }
}
