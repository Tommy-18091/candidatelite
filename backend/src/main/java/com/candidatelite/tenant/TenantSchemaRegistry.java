package com.candidatelite.tenant;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import javax.sql.DataSource;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.candidatelite.exception.UnknownTenantException;

/**
 * Tenant id -> verified schema name, plus the one shared connection pool used for all tenant
 * schemas.
 *
 * <p>A tenant is registered at startup (every ACTIVE tenant) and when it is provisioned. Before
 * registration the schema is migrated and its {@code tenant_metadata} row is checked against the
 * expected tenant id. Unknown tenant ids raise {@link UnknownTenantException}: there is no
 * default schema and no fallback.
 */
public class TenantSchemaRegistry {

    private static final Logger LOG = LoggerFactory.getLogger(TenantSchemaRegistry.class);
    /** The only database server configured today; see TenantSchema.connectionConfigRef. */
    public static final String DEFAULT_CONNECTION_REF = "default";

    private final Map<UUID, String> schemas = new ConcurrentHashMap<>();
    private final DataSource tenantPool;
    private final TenantMigrator migrator;

    public TenantSchemaRegistry(DataSource tenantPool, TenantMigrator migrator) {
        this.tenantPool = tenantPool;
        this.migrator = migrator;
    }

    /**
     * Migrates the schema, verifies it belongs to the tenant and makes it available.
     *
     * @return the schema version now applied
     */
    public synchronized String register(UUID tenantId, String schemaName, String connectionConfigRef) {
        TenantNames.requireValidSchemaName(schemaName);
        if (!DEFAULT_CONNECTION_REF.equals(connectionConfigRef)) {
            throw new IllegalStateException("Unsupported connection config ref: " + connectionConfigRef);
        }
        if (schemas.containsKey(tenantId)) {
            throw new IllegalStateException("Tenant already registered: " + tenantId);
        }
        String version = migrator.migrate(tenantPool, schemaName, tenantId);
        verifyOwnership(schemaName, tenantId);
        schemas.put(tenantId, schemaName);
        LOG.info("Registered tenant schema {} (v{})", schemaName, version);
        return version;
    }

    /** The verified schema of a registered tenant. */
    public String schemaFor(UUID tenantId) {
        String schema = tenantId == null ? null : schemas.get(tenantId);
        if (schema == null) {
            throw new UnknownTenantException("No schema registered for tenant " + tenantId);
        }
        return schema;
    }

    public boolean isRegistered(UUID tenantId) {
        return tenantId != null && schemas.containsKey(tenantId);
    }

    public void unregister(UUID tenantId) {
        schemas.remove(tenantId);
    }

    public DataSource tenantPool() {
        return tenantPool;
    }

    public int size() {
        return schemas.size();
    }

    private void verifyOwnership(String schemaName, UUID expectedTenantId) {
        try (Connection c = tenantPool.getConnection();
             Statement st = c.createStatement();
             ResultSet rs = st.executeQuery(
                     "SELECT tenant_id FROM " + TenantNames.quoted(schemaName) + ".tenant_metadata")) {
            UUID actual = rs.next() ? rs.getObject(1, UUID.class) : null;
            c.rollback();
            if (!expectedTenantId.equals(actual)) {
                LOG.error("Schema {} belongs to company {}, not {}: refusing to use it", schemaName, actual, expectedTenantId);
                throw new IllegalStateException("Tenant schema ownership mismatch for " + schemaName
                        + ": expected " + expectedTenantId + " but found " + actual);
            }
        } catch (SQLException e) {
            LOG.error("Cannot verify ownership of tenant schema {}", schemaName, e);
            throw new IllegalStateException("Cannot verify tenant schema ownership", e);
        }
    }
}
