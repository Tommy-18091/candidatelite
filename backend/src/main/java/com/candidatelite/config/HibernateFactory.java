package com.candidatelite.config;

import javax.sql.DataSource;

import org.hibernate.SessionFactory;
import org.hibernate.cfg.AvailableSettings;
import org.hibernate.cfg.Configuration;
import org.hibernate.context.spi.CurrentTenantIdentifierResolver;
import org.hibernate.engine.jdbc.connections.spi.MultiTenantConnectionProvider;

/**
 * Builds the two Hibernate SessionFactories (decision D-021):
 * <ul>
 *   <li>control plane: one fixed database, mappings in {@code hibernate.cfg.xml};</li>
 *   <li>tenants: schema-per-tenant (one {@code db<organization id>} schema per company), mappings in
 *       {@code hibernate-tenant.cfg.xml}; the schema is chosen per session by
 *       {@link com.candidatelite.tenant.TenantConnectionProvider}.</li>
 * </ul>
 * The schema is owned by Flyway; Hibernate never creates or alters tables.
 */
public final class HibernateFactory {

    private HibernateFactory() {
    }

    public static SessionFactory controlPlane(DataSource dataSource) {
        Configuration cfg = new Configuration().configure("hibernate.cfg.xml");
        cfg.getProperties().put(AvailableSettings.JAKARTA_NON_JTA_DATASOURCE, dataSource);
        return cfg.buildSessionFactory();
    }

    public static SessionFactory tenants(MultiTenantConnectionProvider<String> connectionProvider,
                                         CurrentTenantIdentifierResolver<String> resolver) {
        Configuration cfg = new Configuration().configure("hibernate-tenant.cfg.xml");
        cfg.getProperties().put(AvailableSettings.MULTI_TENANT_CONNECTION_PROVIDER, connectionProvider);
        cfg.getProperties().put(AvailableSettings.MULTI_TENANT_IDENTIFIER_RESOLVER, resolver);
        // There may be no tenant yet at startup, and there is no "default" tenant database to
        // inspect. Disabling boot-time metadata access means Hibernate never asks for one.
        cfg.getProperties().put(AvailableSettings.ALLOW_METADATA_ON_BOOT, "false");
        return cfg.buildSessionFactory();
    }
}
