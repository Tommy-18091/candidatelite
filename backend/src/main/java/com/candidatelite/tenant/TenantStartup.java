package com.candidatelite.tenant;

import java.util.List;

import org.hibernate.SessionFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.candidatelite.dao.TenantSchemaDao;
import com.candidatelite.entity.ProvisioningStatus;
import com.candidatelite.entity.TenantSchema;

/**
 * At startup: registers every ACTIVE tenant schema and applies pending tenant migrations.
 * One broken tenant is logged and skipped; it does not stop the application or other tenants.
 */
public final class TenantStartup {

    private static final Logger LOG = LoggerFactory.getLogger(TenantStartup.class);

    private TenantStartup() {
    }

    public static void registerActiveTenants(SessionFactory controlPlane, TenantSchemaDao dao,
                                             TenantSchemaRegistry registry) {
        List<TenantSchema> active = controlPlane.fromTransaction(s -> dao.findByStatus(s, ProvisioningStatus.ACTIVE));
        for (TenantSchema t : active) {
            try {
                String version = registry.register(t.getTenantId(), t.getSchemaName(), t.getConnectionConfigRef());
                if (version != null && !version.equals(t.getSchemaVersion())) {
                    controlPlane.inTransaction(s -> dao.findById(s, t.getTenantId())
                            .ifPresent(row -> row.setSchemaVersion(version)));
                }
            } catch (RuntimeException e) {
                LOG.error("Tenant {} ({}) not available: {}", t.getTenantId(), t.getSchemaName(), e.getMessage(), e);
            }
        }
        LOG.info("Registered {} of {} active tenant schemas", registry.size(), active.size());
    }
}
