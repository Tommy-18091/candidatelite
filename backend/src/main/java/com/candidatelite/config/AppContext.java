package com.candidatelite.config;

import com.candidatelite.security.SecurityPolicyRegistry;
import com.candidatelite.service.AuditService;
import com.candidatelite.service.AuthService;
import com.candidatelite.service.MembershipService;
import com.candidatelite.tenant.TenantSchemaRegistry;

import jakarta.servlet.ServletContext;

/**
 * What the servlet filters need, hand-wired (no DI container, by design: no Spring).
 * Created by {@link AppBootstrapListener} and stored in the ServletContext; each filter reads it
 * once in {@code init()}. Controllers do not use it: they get their services in the constructor.
 */
public record AppContext(
        TenantSchemaRegistry tenantSchemas,
        SecurityPolicyRegistry securityPolicies,
        AuditService auditService,
        AuthService authService,
        MembershipService membershipService) {

    private static final String ATTRIBUTE = AppContext.class.getName();

    public void bind(ServletContext servletContext) {
        servletContext.setAttribute(ATTRIBUTE, this);
    }

    public static AppContext from(ServletContext servletContext) {
        AppContext ctx = (AppContext) servletContext.getAttribute(ATTRIBUTE);
        if (ctx == null) {
            throw new IllegalStateException("Application context not initialised");
        }
        return ctx;
    }
}
