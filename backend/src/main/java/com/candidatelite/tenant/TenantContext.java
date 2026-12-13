package com.candidatelite.tenant;

/**
 * Request-scoped tenant, set only by {@link TenantResolutionFilter} after the membership has
 * been verified against the control plane, and always cleared in its finally block.
 */
public final class TenantContext {

    private static final ThreadLocal<TenantInfo> CURRENT = new ThreadLocal<>();

    private TenantContext() {
    }

    static void set(TenantInfo tenant) {
        CURRENT.set(tenant);
    }

    public static TenantInfo current() {
        return CURRENT.get();
    }

    public static TenantInfo require() {
        TenantInfo tenant = CURRENT.get();
        if (tenant == null) {
            throw new IllegalStateException("No tenant resolved for this request");
        }
        return tenant;
    }

    static void clear() {
        CURRENT.remove();
    }
}
