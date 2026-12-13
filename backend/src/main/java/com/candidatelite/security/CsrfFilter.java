package com.candidatelite.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Set;

import com.candidatelite.authentication.SessionKeys;
import com.candidatelite.exception.ErrorResponseWriter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Synchronizer-token CSRF protection (decision D-050) for state-changing requests on
 * session-protected endpoints: the X-CSRF-Token header must equal the token stored in the
 * HttpSession. Public endpoints (login, signup) rely on SameSite=Lax plus rate limits.
 */
public class CsrfFilter extends HttpFilter {

    private static final Logger LOG = LoggerFactory.getLogger(CsrfFilter.class);

    private static final long serialVersionUID = 1L;
    public static final String HEADER = "X-CSRF-Token";
    private static final Set<String> SAFE_METHODS = Set.of("GET", "HEAD", "OPTIONS");

    @Override
    protected void doFilter(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        EndpointRule rule = RequestContextFilter.rule(request);
        if (rule.access() == AccessLevel.PUBLIC || SAFE_METHODS.contains(request.getMethod())) {
            chain.doFilter(request, response);
            return;
        }
        HttpSession session = request.getSession(false);
        Object expected = session == null ? null : session.getAttribute(SessionKeys.CSRF_TOKEN);
        String actual = request.getHeader(HEADER);
        if (!(expected instanceof String token) || actual == null
                || !MessageDigest.isEqual(token.getBytes(StandardCharsets.UTF_8),
                                          actual.getBytes(StandardCharsets.UTF_8))) {
            LOG.warn("CSRF check failed for {} {}: token {} (session {}); possible cross-site request forgery",
                    request.getMethod(), request.getRequestURI(), actual == null ? "missing" : "does not match",
                    session == null ? "absent" : "present");
            ErrorResponseWriter.write(response, 403, "CSRF_TOKEN_INVALID", "Missing or invalid CSRF token");
            return;
        }
        chain.doFilter(request, response);
    }
}
