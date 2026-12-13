package com.candidatelite.tenant;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.UUID;

import javax.sql.DataSource;

import org.hibernate.engine.jdbc.connections.spi.MultiTenantConnectionProvider;

import com.candidatelite.exception.UnknownTenantException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Hibernate's hook for schema-per-tenant. For the tenant identifier a Hibernate session was
 * opened with, it borrows a connection from the shared tenant pool and points it at that
 * tenant's schema ({@code search_path = db<organization id>}, without public). On release the
 * search_path is reset before the connection goes back to the pool.
 *
 * <p>The pool runs with auto-commit off, so the {@code SET search_path} issued by
 * {@link Connection#setSchema} opens a transaction; it is committed immediately, otherwise a
 * later rollback in the same Hibernate session would silently revert the search_path.
 *
 * <p>There is deliberately no "any" connection: everything requires a known tenant.
 */
public class TenantConnectionProvider implements MultiTenantConnectionProvider<String> {

    private static final Logger LOG = LoggerFactory.getLogger(TenantConnectionProvider.class);

    private static final long serialVersionUID = 1L;
    /** search_path while a connection sits idle in the pool: no tenant schema at all. */
    static final String NEUTRAL_SCHEMA = "pg_catalog";

    private final transient TenantSchemaRegistry registry;

    public TenantConnectionProvider(TenantSchemaRegistry registry) {
        this.registry = registry;
    }

    @Override
    public Connection getAnyConnection() {
        throw new UnknownTenantException("A tenant identifier is required");
    }

    @Override
    public void releaseAnyConnection(Connection connection) throws SQLException {
        connection.close();
    }

    @Override
    public Connection getConnection(String tenantIdentifier) throws SQLException {
        String schema = registry.schemaFor(parse(tenantIdentifier));
        DataSource pool = registry.tenantPool();
        Connection connection = pool.getConnection();
        try {
            connection.setSchema(schema);
            if (!connection.getAutoCommit()) {
                connection.commit();
            }
            return connection;
        } catch (SQLException | RuntimeException e) {
            LOG.error("Cannot switch connection to tenant schema {}", schema, e);
            connection.close();
            throw e;
        }
    }

    @Override
    public void releaseConnection(String tenantIdentifier, Connection connection) throws SQLException {
        try {
            if (!connection.isClosed()) {
                if (!connection.getAutoCommit()) {
                    connection.rollback();          // never leave a transaction open in the pool
                }
                connection.setSchema(NEUTRAL_SCHEMA);
                if (!connection.getAutoCommit()) {
                    connection.commit();
                }
            }
        } finally {
            connection.close();
        }
    }

    @Override
    public boolean supportsAggressiveRelease() {
        return false;
    }

    @Override
    public boolean isUnwrappableAs(Class<?> unwrapType) {
        return unwrapType.isInstance(this);
    }

    @Override
    public <T> T unwrap(Class<T> unwrapType) {
        if (isUnwrappableAs(unwrapType)) {
            return unwrapType.cast(this);
        }
        throw new IllegalArgumentException("Cannot unwrap to " + unwrapType);
    }

    private static UUID parse(String tenantIdentifier) {
        try {
            return UUID.fromString(tenantIdentifier);
        } catch (IllegalArgumentException | NullPointerException e) {
            LOG.warn("Malformed tenant identifier rejected");
            throw new UnknownTenantException("Malformed tenant identifier");
        }
    }
}
