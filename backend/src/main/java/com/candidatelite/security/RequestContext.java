package com.candidatelite.security;

import java.util.UUID;

/**
 * Request-scoped facts gathered by the filters: request id, client IP, user agent and,
 * once authenticated, the user id. Stored in a ThreadLocal and always cleared by
 * {@link RequestContextFilter} in a finally block.
 */
public final class RequestContext {

    private static final ThreadLocal<RequestContext> CURRENT = new ThreadLocal<>();

    private final String requestId;
    private final String ipAddress;
    private final String userAgent;
    private volatile UUID userId;

    public RequestContext(String requestId, String ipAddress, String userAgent) {
        this.requestId = requestId;
        this.ipAddress = ipAddress;
        this.userAgent = userAgent;
    }

    public static void set(RequestContext ctx) {
        CURRENT.set(ctx);
    }

    public static RequestContext current() {
        return CURRENT.get();
    }

    public static RequestContext require() {
        RequestContext ctx = CURRENT.get();
        if (ctx == null) {
            throw new IllegalStateException("No request context");
        }
        return ctx;
    }

    public static String currentRequestId() {
        RequestContext ctx = CURRENT.get();
        return ctx == null ? null : ctx.requestId;
    }

    public static void clear() {
        CURRENT.remove();
    }

    public String requestId() { return requestId; }
    public String ipAddress() { return ipAddress; }
    public String userAgent() { return userAgent; }
    public UUID userId() { return userId; }
    public void setUserId(UUID userId) { this.userId = userId; }
}
