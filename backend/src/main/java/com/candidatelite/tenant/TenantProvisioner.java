package com.candidatelite.tenant;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

import javax.sql.DataSource;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Creates (and, only as compensation for a failed sign-up, drops) tenant schemas in the
 * application database. Names are validated by {@link TenantNames} before use.
 */
public class TenantProvisioner {

    private static final Logger LOG = LoggerFactory.getLogger(TenantProvisioner.class);

    private final DataSource dataSource;

    public TenantProvisioner(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public void createSchema(String schemaName) {
        execute("CREATE SCHEMA " + TenantNames.quoted(schemaName));
        LOG.info("Created tenant schema {}", schemaName);
    }

    /** Only for undoing a provisioning attempt that failed before the tenant became ACTIVE. */
    public void dropSchemaForCompensation(String schemaName) {
        execute("DROP SCHEMA IF EXISTS " + TenantNames.quoted(schemaName) + " CASCADE");
        LOG.warn("Dropped tenant schema {} after failed provisioning", schemaName);
    }

    private void execute(String sql) {
        try (Connection c = dataSource.getConnection()) {
            try (Statement st = c.createStatement()) {
                st.execute(sql);
                c.commit();
            } catch (SQLException e) {
                LOG.error("Tenant schema DDL failed, rolling back: {}", e.getMessage());
                c.rollback();
                throw e;
            }
        } catch (SQLException e) {
            LOG.error("Tenant schema DDL failed", e);
            throw new IllegalStateException("Tenant schema DDL failed: " + e.getMessage(), e);
        }
    }
}
