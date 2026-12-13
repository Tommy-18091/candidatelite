package com.candidatelite.dao;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.hibernate.Session;

import com.candidatelite.entity.ProvisioningStatus;
import com.candidatelite.entity.TenantSchema;

/** Persistence for {@link TenantSchema} (table tenant_schema_registry). */
public class TenantSchemaDao {

    public Optional<TenantSchema> findById(Session s, UUID tenantId) {
        return Optional.ofNullable(s.get(TenantSchema.class, tenantId));
    }

    public List<TenantSchema> findByStatus(Session s, ProvisioningStatus status) {
        return s.createSelectionQuery("from TenantSchema t where t.status = :st order by t.schemaName",
                        TenantSchema.class)
                .setParameter("st", status)
                .getResultList();
    }

    public void persist(Session s, TenantSchema tenantSchema) {
        s.persist(tenantSchema);
    }
}
