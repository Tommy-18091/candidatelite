package com.candidatelite.authentication;

import java.io.IOException;
import java.util.UUID;

import org.slf4j.MDC;

import com.candidatelite.config.AppContext;
import com.candidatelite.exception.ErrorResponseWriter;
import com.candidatelite.security.AccessLevel;
import com.candidatelite.security.RequestContext;
import com.candidatelite.security.RequestContextFilter;
import com.candidatelite.service.AuthService;

import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Rejects requests to non-public endpoints that have no valid authenticated HttpSession.
 * Public endpoints are those marked access="public" in security.xml.
 * Also re-checks that the account is still ACTIVE, so a deactivated user's existing
 * sessions stop working on their next request.
 *
 * <p>While a temporary password has not been changed (D-102), every {@code tenant} endpoint is
 * refused with 403 PASSWORD_CHANGE_REQUIRED; {@code authenticated} endpoints (me, logout,
 * change-password) still work.
 */
public class AuthenticationFilter extends HttpFilter {

    private static final Logger LOG = LoggerFactory.getLogger(AuthenticationFilter.class);

    private static final long serialVersionUID = 1L;
    private transient AuthService authService;

    @Override
    public void init(FilterConfig config) throws ServletException {
        super.init(config);
        authService = AppContext.from(config.getServletContext()).authService();
    }

    @Override
    protected void doFilter(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        if (RequestContextFilter.rule(request).access() == AccessLevel.PUBLIC) {
            LOG.debug("Public endpoint {} {}: no authentication needed", request.getMethod(), request.getRequestURI());
            chain.doFilter(request, response);
            return;
        }
        HttpSession session = request.getSession(false);
        UUID userId = SessionManager.authenticatedUserId(session);
        if (userId == null) {
            if (request.getRequestedSessionId() != null && !request.isRequestedSessionIdValid()) {
                // The browser sent a JSESSIONID that Tomcat no longer knows: timed out, logged out,
                // server restarted, or forged. The id itself is never logged (it is a credential).
                LOG.warn("Session cookie expired or invalid for {} {}: asking the user to log in again",
                        request.getMethod(), request.getRequestURI());
            } else if (session == null) {
                LOG.info("No session cookie for {} {}: authentication required", request.getMethod(), request.getRequestURI());
            } else {
                LOG.info("Session is not signed in for {} {}: authentication required", request.getMethod(), request.getRequestURI());
            }
            ErrorResponseWriter.write(response, 401, "UNAUTHENTICATED", "Authentication required");
            return;
        }
        if (!authService.isAccountActive(userId)) {
            LOG.warn("Account {} is no longer active: session invalidated, asking the user to log in again", userId);
            session.invalidate();
            ErrorResponseWriter.write(response, 401, "UNAUTHENTICATED", "Authentication required");
            return;
        }
        if (SessionManager.passwordChangeRequired(session)
                && RequestContextFilter.rule(request).access() == AccessLevel.TENANT) {
            LOG.info("User {} must change the temporary password first: {} {} refused", userId,
                    request.getMethod(), request.getRequestURI());
            ErrorResponseWriter.write(response, 403, "PASSWORD_CHANGE_REQUIRED",
                    "Change your temporary password first");
            return;
        }
        RequestContext.require().setUserId(userId);
        MDC.put("userId", userId.toString());
        LOG.debug("Authenticated user {}", userId);
        chain.doFilter(request, response);
    }
}
