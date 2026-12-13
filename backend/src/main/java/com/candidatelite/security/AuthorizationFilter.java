package com.candidatelite.security;

import java.io.IOException;
import java.util.Map;

import com.candidatelite.config.AppContext;
import com.candidatelite.entity.AuditAction;
import com.candidatelite.entity.AuditOutcome;
import com.candidatelite.exception.ErrorResponseWriter;
import com.candidatelite.service.AuditService;
import com.candidatelite.tenant.TenantContext;
import com.candidatelite.tenant.TenantInfo;

import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Role-based access control. Runs after tenant resolution, so the role it checks is the
 * one just read from the control plane for the verified active organization.
 */
public class AuthorizationFilter extends HttpFilter {

    private static final Logger LOG = LoggerFactory.getLogger(AuthorizationFilter.class);

    private static final long serialVersionUID = 1L;
    private transient AuditService audit;

    @Override
    public void init(FilterConfig config) throws ServletException {
        super.init(config);
        audit = AppContext.from(config.getServletContext()).auditService();
    }

    @Override
    protected void doFilter(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        EndpointRule rule = RequestContextFilter.rule(request);
        if (rule.access() != AccessLevel.TENANT || rule.roles().isEmpty()) {
            chain.doFilter(request, response);
            return;
        }
        TenantInfo tenant = TenantContext.require();
        if (!rule.allows(tenant.role())) {
            LOG.warn("Role {} may not call {} {}: access denied", tenant.role(), request.getMethod(), rule.path().source());
            audit.record(AuditAction.ACCESS_DENIED, AuditOutcome.DENIED, "ENDPOINT",
                    request.getMethod() + " " + rule.path().source(),
                    Map.of("reason", "ROLE", "role", tenant.role().name()));
            ErrorResponseWriter.write(response, 403, "FORBIDDEN",
                    "Your role does not allow this operation");
            return;
        }
        LOG.debug("Role {} allowed for {} {}", tenant.role(), request.getMethod(), rule.path().source());
        chain.doFilter(request, response);
    }
}
