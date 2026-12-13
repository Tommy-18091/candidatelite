package com.candidatelite.tenant;

import java.util.Map;
import java.util.UUID;

import javax.sql.DataSource;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;

/**
 * Applies the tenant migrations (classpath:db/tenant) to one tenant schema with Flyway.
 * Each schema keeps its own flyway_schema_history, so tenants can be migrated independently.
 */
public class TenantMigrator {

    public static final String LOCATION = "classpath:db/tenant";

    /** @return the schema version now applied */
    public String migrate(DataSource dataSource, String schemaName, UUID tenantId) {
        Flyway flyway = Flyway.configure()
                .dataSource(dataSource)
                .schemas(TenantNames.requireValidSchemaName(schemaName))
                .defaultSchema(schemaName)
                .createSchemas(false)          // the provisioner creates it; never create by accident
                .locations(LOCATION)
                .placeholders(Map.of("tenantId", tenantId.toString()))
                .load();
        flyway.migrate();
        MigrationInfo current = flyway.info().current();
        return current == null ? null : current.getVersion().getVersion();
    }
}
