package com.candidatelite.it;

import static com.candidatelite.it.ApiClient.signupBody;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Properties;
import java.util.UUID;

import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.candidatelite.config.DataSourceFactory;
import com.candidatelite.config.DbServerConfig;
import com.candidatelite.config.HibernateFactory;
import com.candidatelite.exception.UnknownTenantException;
import com.candidatelite.tenant.TenantConnectionProvider;
import com.candidatelite.tenant.TenantIdentifierResolver;
import com.candidatelite.tenant.TenantMigrator;
import com.candidatelite.tenant.TenantNames;
import com.candidatelite.tenant.TenantSchemaRegistry;
import com.zaxxer.hikari.HikariDataSource;

/**
 * Proves the Hibernate schema-per-tenant wiring against the real database, using the
 * production classes (TenantSchemaRegistry, TenantConnectionProvider, HibernateFactory):
 * sessions opened for tenant A only see schema A, never B and never the public AAA tables.
 */
class TenantSchemaRoutingIT {

    private static HikariDataSource pool;
    private static SessionFactory tenants;
    private static UUID tenantA;
    private static UUID tenantB;

    @BeforeAll
    static void setUp() throws Exception {
        String s = TestData.suffix();
        tenantA = signup(s, "a");
        tenantB = signup(s, "b");

        Properties p = TestData.config();
        DbServerConfig server = new DbServerConfig(p.getProperty("db.server.default.host"),
                Integer.parseInt(p.getProperty("db.server.default.port", "5432")),
                p.getProperty("db.server.default.username"), p.getProperty("db.server.default.password"));
        pool = DataSourceFactory.create(server, p.getProperty("app.database", "candidatelite"),
                "it-tenants", 3, 0, "pg_catalog");
        TenantSchemaRegistry registry = new TenantSchemaRegistry(pool, new TenantMigrator());
        registry.register(tenantA, TenantNames.schemaName(tenantA), "default");   // Flyway: already migrated, no-op
        registry.register(tenantB, TenantNames.schemaName(tenantB), "default");
        tenants = HibernateFactory.tenants(new TenantConnectionProvider(registry), new TenantIdentifierResolver());
    }

    @AfterAll
    static void tearDown() {
        if (tenants != null) tenants.close();
        if (pool != null) pool.close();
    }

    private static UUID signup(String s, String label) throws Exception {
        ApiClient.Response r = new ApiClient().post("/api/auth/signup",
                signupBody("r" + label + "_" + s, "r" + label + "_" + s + "@it.test",
                        TestData.orgName(s, label), TestData.PASSWORD));
        assertEquals(201, r.status(), r.body().toString());
        return UUID.fromString(r.data().path("activeTenant").path("tenantId").asText());
    }

    private static Session open(UUID tenant) {
        return tenants.withOptions().tenantIdentifier(tenant.toString()).openSession();
    }

    /** Unqualified table name: resolved through the connection's search_path. */
    private static UUID ownerSeenBy(Session session) {
        return session.createNativeQuery("SELECT tenant_id FROM tenant_metadata", UUID.class).getSingleResult();
    }

    @Test
    void eachTenantSessionSeesOnlyItsOwnSchema() {
        try (Session a = open(tenantA); Session b = open(tenantB)) {
            assertEquals(tenantA, ownerSeenBy(a));
            assertEquals(tenantB, ownerSeenBy(b));
        }
    }

    @Test
    void publicAaaTablesAreNotVisibleFromATenantSession() {
        try (Session a = open(tenantA)) {
            assertThrows(Exception.class,
                    () -> a.createNativeQuery("SELECT count(*) FROM users", Long.class).getSingleResult());
        }
    }

    @Test
    void rollbackDoesNotResetTheSchema() {
        try (Session a = open(tenantA)) {
            a.beginTransaction();
            assertEquals(tenantA, ownerSeenBy(a));
            a.getTransaction().rollback();
            a.beginTransaction();
            assertEquals(tenantA, ownerSeenBy(a), "search_path must survive a rollback");
            a.getTransaction().commit();
        }
    }

    @Test
    void pooledConnectionsAreReusedAcrossTenantsWithoutLeaking() {
        // pool max is 3: 20 alternating sessions must reuse connections and still route correctly
        for (int i = 0; i < 20; i++) {
            UUID t = i % 2 == 0 ? tenantA : tenantB;
            try (Session s = open(t)) {
                assertEquals(t, ownerSeenBy(s));
            }
        }
    }

    @Test
    void unknownTenantIsRejected() {
        assertThrows(UnknownTenantException.class, () -> {
            try (Session s = open(UUID.randomUUID())) {
                ownerSeenBy(s);
            }
        });
    }
}
