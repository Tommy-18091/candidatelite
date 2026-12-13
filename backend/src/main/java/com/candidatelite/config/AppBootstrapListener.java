package com.candidatelite.config;

import java.sql.Driver;
import java.sql.DriverManager;
import java.time.Clock;
import java.time.Duration;
import java.util.Collections;

import org.apache.camel.CamelContext;
import org.flywaydb.core.Flyway;
import org.hibernate.SessionFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.candidatelite.controller.AuditController;
import com.candidatelite.controller.AuthController;
import com.candidatelite.controller.CandidateController;
import com.candidatelite.controller.JobController;
import com.candidatelite.controller.TeamController;
import com.candidatelite.controller.HealthController;
import com.candidatelite.controller.OrganizationController;
import com.candidatelite.dao.AuditLogDao;
import com.candidatelite.dao.CandidateDao;
import com.candidatelite.dao.JobDao;
import com.candidatelite.dao.TeamDao;
import com.candidatelite.dao.MembershipDao;
import com.candidatelite.dao.OrganizationDao;
import com.candidatelite.dao.TenantSchemaDao;
import com.candidatelite.dao.UserDao;
import com.candidatelite.dispatcher.CentralDispatcher;
import com.candidatelite.factory.ControllerFactory;
import com.candidatelite.routing.CamelBootstrap;
import com.candidatelite.security.PasswordHasher;
import com.candidatelite.security.SecurityPolicyLoader;
import com.candidatelite.security.SecurityPolicyRegistry;
import com.candidatelite.service.AuditService;
import com.candidatelite.service.AuthService;
import com.candidatelite.service.CandidateService;
import com.candidatelite.service.JobService;
import com.candidatelite.service.RecruiterService;
import com.candidatelite.service.TeamService;
import com.candidatelite.service.MembershipService;
import com.candidatelite.service.SignupService;
import com.candidatelite.tenant.TenantConnectionProvider;
import com.candidatelite.tenant.TenantIdentifierResolver;
import com.candidatelite.tenant.TenantMigrator;
import com.candidatelite.tenant.TenantProvisioner;
import com.candidatelite.tenant.TenantSchemaRegistry;
import com.candidatelite.tenant.TenantSessions;
import com.candidatelite.tenant.TenantStartup;
import com.zaxxer.hikari.HikariDataSource;

import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;

/**
 * Composition root. Startup order:
 * config -> pools -> Flyway (public schema) -> Hibernate (control plane)
 * -> tenant schema registry + Hibernate (tenants) -> security policy -> services
 * -> register active tenant schemas -> controllers -> Camel.
 * Any failure aborts deployment; shutdown releases everything.
 *
 * <p>One database ("candidatelite"): AAA tables in schema public, one schema per organization.
 * Two pools on that database: control plane (search_path public) and tenants (search_path set
 * per Hibernate session by TenantConnectionProvider), so tenant traffic cannot starve logins.
 */
public class AppBootstrapListener implements ServletContextListener {

    private static final Logger LOG = LoggerFactory.getLogger(AppBootstrapListener.class);

    private HikariDataSource controlPlaneDataSource;
    private SessionFactory controlPlaneSessionFactory;
    private SessionFactory tenantSessionFactory;
    private HikariDataSource tenantPool;
    private CamelContext camel;

    @Override
    public void contextInitialized(ServletContextEvent event) {
        ServletContext servletContext = event.getServletContext();
        try {
            AppConfig config = AppConfig.load();
            LOG.info("Configuration loaded from {}", config.source());
            servletContext.getSessionCookieConfig().setSecure(config.getBoolean("session.cookie.secure", true));

            String database = config.get("app.database", "candidatelite");
            DbServerConfig server = config.dbServer(TenantSchemaRegistry.DEFAULT_CONNECTION_REF);
            controlPlaneDataSource = DataSourceFactory.create(server, database, "control-plane",
                    config.getInt("controlplane.pool.max", 10), 2, "public");
            tenantPool = DataSourceFactory.create(server, database, "tenants",
                    config.getInt("tenant.pool.max", 10), 0, "pg_catalog");

            Flyway.configure().dataSource(controlPlaneDataSource)
                    .schemas("public").defaultSchema("public")
                    .locations("classpath:db/controlplane").load().migrate();
            controlPlaneSessionFactory = HibernateFactory.controlPlane(controlPlaneDataSource);

            TenantSchemaRegistry tenantSchemas = new TenantSchemaRegistry(tenantPool, new TenantMigrator());
            tenantSessionFactory = HibernateFactory.tenants(
                    new TenantConnectionProvider(tenantSchemas), new TenantIdentifierResolver());

            SecurityPolicyRegistry policies = SecurityPolicyLoader.loadFromClasspath("security.xml");
            LOG.info("Security policy loaded: {} endpoint rules", policies.rules().size());

            UserDao userDao = new UserDao();
            OrganizationDao organizationDao = new OrganizationDao();
            MembershipDao membershipDao = new MembershipDao();
            TenantSchemaDao tenantSchemaDao = new TenantSchemaDao();
            PasswordHasher hasher = new PasswordHasher(config.getInt("auth.bcrypt.cost", 12));

            AuditService audit = new AuditService(controlPlaneSessionFactory, new AuditLogDao());
            AuthService auth = new AuthService(controlPlaneSessionFactory, userDao, membershipDao, hasher, audit,
                    Clock.systemUTC(), config.getInt("auth.lockout.max-attempts", 5),
                    Duration.ofMinutes(config.getInt("auth.lockout.minutes", 15)));
            MembershipService memberships = new MembershipService(controlPlaneSessionFactory, membershipDao);
            SignupService signup = new SignupService(controlPlaneSessionFactory, userDao, organizationDao,
                    tenantSchemaDao, membershipDao, hasher, new TenantProvisioner(tenantPool),
                    tenantSchemas, audit);

            TenantSessions tenantSessions = new TenantSessions(tenantSessionFactory);
            TeamDao teamDao = new TeamDao();
            JobDao jobDao = new JobDao();
            RecruiterService recruiters = new RecruiterService(controlPlaneSessionFactory, tenantSessions, userDao,
                    membershipDao, teamDao, hasher, audit);
            TeamService teams = new TeamService(tenantSessions, teamDao, audit);
            JobService jobs = new JobService(tenantSessions, jobDao, teamDao, audit);
            CandidateService candidates = new CandidateService(tenantSessions, controlPlaneSessionFactory,
                    new CandidateDao(), teamDao, jobDao, userDao, audit);

            TenantStartup.registerActiveTenants(controlPlaneSessionFactory, tenantSchemaDao, tenantSchemas);

            ControllerFactory controllers = ControllerFactory.builder()
                    .register(new HealthController(controlPlaneSessionFactory))
                    .register(new AuthController(auth, signup, memberships))
                    .register(new OrganizationController(recruiters))
                    .register(new TeamController(teams))
                    .register(new JobController(jobs))
                    .register(new CandidateController(candidates))
                    .register(new AuditController(audit))
                    .build();

            new AppContext(tenantSchemas, policies, audit, auth, memberships).bind(servletContext);

            camel = CamelBootstrap.start(new CentralDispatcher(controllers));
            LOG.info("CandidateLite started: {} API operations", controllers.operations().size());
        } catch (Exception e) {
            LOG.error("Startup failed", e);
            shutdown();
            throw new IllegalStateException("CandidateLite failed to start", e);
        }
    }

    @Override
    public void contextDestroyed(ServletContextEvent event) {
        shutdown();
    }

    private void shutdown() {
        if (camel != null) {
            quietly("Camel", camel::stop);
        }
        if (tenantSessionFactory != null) {
            quietly("tenant SessionFactory", tenantSessionFactory::close);
        }
        if (controlPlaneSessionFactory != null) {
            quietly("control-plane SessionFactory", controlPlaneSessionFactory::close);
        }
        if (tenantPool != null) {
            quietly("tenant pool", tenantPool::close);
        }
        if (controlPlaneDataSource != null) {
            quietly("control-plane pool", controlPlaneDataSource::close);
        }
        // Avoid a classloader leak on redeploy: deregister JDBC drivers loaded by this webapp.
        ClassLoader webapp = Thread.currentThread().getContextClassLoader();
        for (Driver driver : Collections.list(DriverManager.getDrivers())) {
            if (driver.getClass().getClassLoader() == webapp) {
                quietly("JDBC driver", () -> DriverManager.deregisterDriver(driver));
            }
        }
    }

    private interface Action {
        void run() throws Exception;
    }

    private static void quietly(String what, Action action) {
        try {
            action.run();
        } catch (Exception e) {
            LOG.warn("Error while closing {}", what, e);
        }
    }
}
