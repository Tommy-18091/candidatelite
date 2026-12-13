package com.candidatelite.security;

import java.io.IOException;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

import com.candidatelite.config.AppContext;
import com.candidatelite.exception.ErrorResponseWriter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * First filter for /api/*. Assigns a request id, fills the logging MDC and
 * {@link RequestContext}, finds the security.xml rule for the request (deny by default)
 * and converts anything unexpected into a JSON 500. Always cleans up ThreadLocals.
 */
public class RequestContextFilter extends HttpFilter {

    private static final long serialVersionUID = 1L;
    private static final Logger LOG = LoggerFactory.getLogger(RequestContextFilter.class);

    /** Request attribute holding the matched {@link EndpointRule}. */
    public static final String RULE_ATTRIBUTE = EndpointRule.class.getName();

    private transient SecurityPolicyRegistry policies;

    @Override
    public void init(FilterConfig config) throws ServletException {
        super.init(config);
        policies = AppContext.from(config.getServletContext()).securityPolicies();
    }

    @Override
    protected void doFilter(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        String requestId = UUID.randomUUID().toString();
        RequestContext.set(new RequestContext(requestId, request.getRemoteAddr(),
                truncate(request.getHeader("User-Agent"), 255)));
        MDC.put("requestId", requestId);
        MDC.put("ip", request.getRemoteAddr());
        response.setHeader("X-Request-Id", requestId);
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("Cache-Control", "no-store");
        long start = System.nanoTime();
        try {
            String path = request.getRequestURI().substring(request.getContextPath().length());
            SecurityPolicyRegistry.Match match = policies.match(request.getMethod(), path);
            if (match instanceof SecurityPolicyRegistry.Match.Found found) {
                request.setAttribute(RULE_ATTRIBUTE, found.rule());
                LOG.debug("Request {} {} matched rule access={} roles={}", request.getMethod(), path,
                        found.rule().access(), found.rule().roles());
                chain.doFilter(request, response);
            } else if (match instanceof SecurityPolicyRegistry.Match.MethodNotAllowed) {
                LOG.warn("Method not allowed: {} {} (no rule in security.xml for this method)", request.getMethod(), path);
                ErrorResponseWriter.write(response, 405, "METHOD_NOT_ALLOWED", "Method not allowed");
            } else {
                LOG.warn("Unknown API endpoint: {} {} (not in security.xml; probing?)", request.getMethod(), path);
                ErrorResponseWriter.write(response, 404, "NOT_FOUND", "Resource not found");
            }
        } catch (Exception e) {
            LOG.error("Unhandled error in request pipeline", e);
            ErrorResponseWriter.write(response, 500, "INTERNAL_ERROR", "An unexpected error occurred");
        } finally {
            LOG.info("{} {} -> {} ({} ms)", request.getMethod(), request.getRequestURI(),
                    response.getStatus(), (System.nanoTime() - start) / 1_000_000);
            MDC.clear();
            RequestContext.clear();
        }
    }

    public static EndpointRule rule(HttpServletRequest request) {
        EndpointRule rule = (EndpointRule) request.getAttribute(RULE_ATTRIBUTE);
        if (rule == null) {
            throw new IllegalStateException("No security rule resolved for request");
        }
        return rule;
    }

    private static String truncate(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }
}
