package com.candidatelite.tenant;

import java.io.IOException;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.MDC;

import com.candidatelite.authentication.SessionKeys;
import com.candidatelite.authentication.SessionManager;
import com.candidatelite.config.AppContext;
import com.candidatelite.dao.MembershipSummary;
import com.candidatelite.entity.AuditAction;
import com.candidatelite.entity.AuditOutcome;
import com.candidatelite.exception.ErrorResponseWriter;
import com.candidatelite.security.AccessLevel;
import com.candidatelite.security.RequestContext;
import com.candidatelite.security.RequestContextFilter;
import com.candidatelite.service.AuditService;
import com.candidatelite.service.MembershipService;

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
 * For access="tenant" endpoints: takes ACTIVE_TENANT_ID from the verified HttpSession
 * (never from the client), re-checks the membership and organization in the control plane,
 * confirms the tenant schema is registered, and sets {@link TenantContext}.
 * The context is always cleared in finally.
 */
public class TenantResolutionFilter extends HttpFilter {

    private static final Logger LOG = LoggerFactory.getLogger(TenantResolutionFilter.class);

    private static final long serialVersionUID = 1L;
    private transient MembershipService memberships;
    private transient TenantSchemaRegistry tenantSchemas;
    private transient AuditService audit;

    @Override
    public void init(FilterConfig config) throws ServletException {
        super.init(config);
        AppContext ctx = AppContext.from(config.getServletContext());
        memberships = ctx.membershipService();
        tenantSchemas = ctx.tenantSchemas();
        audit = ctx.auditService();
    }

    @Override
    protected void doFilter(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        if (RequestContextFilter.rule(request).access() != AccessLevel.TENANT) {
            chain.doFilter(request, response);
            return;
        }
        HttpSession session = request.getSession(false);
        UUID userId = RequestContext.require().userId();
        UUID tenantId = SessionManager.activeTenantId(session);
        if (tenantId == null) {
            // Login always stores the company; it is only missing after access was removed.
            LOG.warn("User {} has no company in the session: {} {} refused, asking to sign in again",
                    userId, request.getMethod(), request.getRequestURI());
            ErrorResponseWriter.write(response, 403, "TENANT_ACCESS_DENIED", "Your session has no company; sign in again");
            return;
        }
        Optional<MembershipSummary> membership = memberships.findActive(userId, tenantId);
        if (membership.isEmpty() || !tenantSchemas.isRegistered(tenantId)) {
            LOG.warn("User {} denied access to company {}: {}", userId, tenantId,
                    membership.isEmpty() ? "no active membership" : "company schema not registered");
            session.removeAttribute(SessionKeys.ACTIVE_TENANT_ID);
            audit.recordFor(userId, null, AuditAction.ACCESS_DENIED, AuditOutcome.DENIED,
                    "ORGANIZATION", tenantId.toString(), Map.of("reason", "NO_ACTIVE_MEMBERSHIP"));
            ErrorResponseWriter.write(response, 403, "TENANT_ACCESS_DENIED",
                    "You no longer have access to this organization");
            return;
        }
        try {
            TenantContext.set(new TenantInfo(tenantId, membership.get().role()));
            MDC.put("tenantId", tenantId.toString());
            LOG.debug("Company {} resolved, role {}", tenantId, membership.get().role());
            chain.doFilter(request, response);
        } finally {
            TenantContext.clear();
            MDC.remove("tenantId");
        }
    }
}
