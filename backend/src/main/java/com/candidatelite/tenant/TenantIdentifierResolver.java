package com.candidatelite.tenant;

import org.hibernate.context.spi.CurrentTenantIdentifierResolver;

/**
 * Supplies the tenant identifier from {@link TenantContext} when a session is opened without an
 * explicit one.
 *
 * <p>Hibernate 6 calls this eagerly in {@code sessionFactory.withOptions()}, even when the caller
 * then sets {@code .tenantIdentifier(...)} explicitly. So it must not throw; outside a tenant
 * request it returns {@link #NO_TENANT}, a value that can never be a tenant id (not a UUID).
 * If a session is ever opened with it, {@link TenantConnectionProvider} rejects it: fail closed.
 */
public class TenantIdentifierResolver implements CurrentTenantIdentifierResolver<String> {

    public static final String NO_TENANT = "NO_TENANT";

    @Override
    public String resolveCurrentTenantIdentifier() {
        TenantInfo tenant = TenantContext.current();
        return tenant == null ? NO_TENANT : tenant.tenantId().toString();
    }

    @Override
    public boolean validateExistingCurrentSessions() {
        return true;
    }
}
