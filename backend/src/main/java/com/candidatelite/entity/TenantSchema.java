package com.candidatelite.entity;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Which schema holds a tenant's data. Table {@code tenant_schema_registry}. */
@Entity
@Table(name = "tenant_schema_registry")
public class TenantSchema {

    @Id
    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "schema_name", nullable = false, length = 63, updatable = false)
    private String schemaName;

    /**
     * Key into the external configuration naming the database server that hosts the schema
     * (today always "default"; lets tenants be spread over several servers later). Never a credential.
     */
    @Column(name = "connection_config_ref", nullable = false, length = 50)
    private String connectionConfigRef;

    @Column(name = "schema_version", length = 20)
    private String schemaVersion;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private ProvisioningStatus status = ProvisioningStatus.PROVISIONING;

    protected TenantSchema() {
    }

    public TenantSchema(UUID tenantId, String schemaName, String connectionConfigRef) {
        this.tenantId = tenantId;
        this.schemaName = schemaName;
        this.connectionConfigRef = connectionConfigRef;
    }

    public UUID getTenantId() { return tenantId; }
    public String getSchemaName() { return schemaName; }
    public String getConnectionConfigRef() { return connectionConfigRef; }
    public String getSchemaVersion() { return schemaVersion; }
    public void setSchemaVersion(String schemaVersion) { this.schemaVersion = schemaVersion; }
    public ProvisioningStatus getStatus() { return status; }
    public void setStatus(ProvisioningStatus status) { this.status = status; }
}
