package com.candidatelite.report;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * The HTTP calls made by the API test suite, collected per test for the HTML report.
 * Secrets never reach the report: passwords and CSRF tokens are masked, bodies are shortened.
 */
public final class ApiCallLog {

    /** One request and its response. */
    public record Call(String method, String path, String requestBody, int status, String responseBody, long millis) { }

    private static final Pattern SECRET = Pattern.compile(
            "(\"(?:password|currentPassword|newPassword|temporaryPassword|csrfToken)\"\\s*:\\s*)\"[^\"]*\"");
    private static final int MAX_BODY = 2000;
    private static final List<Call> CALLS = new ArrayList<>();

    private ApiCallLog() {
    }

    public static synchronized void add(String method, String path, String requestBody, int status,
                                        String responseBody, long millis) {
        CALLS.add(new Call(method, path, clean(requestBody), status, clean(responseBody), millis));
    }

    /** Returns the calls recorded since the last drain and forgets them. */
    static synchronized List<Call> drain() {
        List<Call> out = List.copyOf(CALLS);
        CALLS.clear();
        return out;
    }

    static String clean(String body) {
        if (body == null || body.isBlank()) {
            return "";
        }
        String masked = SECRET.matcher(body).replaceAll("$1\"***\"");
        return masked.length() > MAX_BODY ? masked.substring(0, MAX_BODY) + " … (shortened)" : masked;
    }
}
