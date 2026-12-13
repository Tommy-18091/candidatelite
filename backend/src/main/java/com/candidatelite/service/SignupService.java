package com.candidatelite.service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.hibernate.SessionFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.candidatelite.dao.MembershipSummary;
import com.candidatelite.dao.OrganizationDao;
import com.candidatelite.dao.TenantSchemaDao;
import com.candidatelite.dao.UserDao;
import com.candidatelite.entity.AuditAction;
import com.candidatelite.entity.AuditOutcome;
import com.candidatelite.entity.Membership;
import com.candidatelite.entity.Organization;
import com.candidatelite.entity.ProvisioningStatus;
import com.candidatelite.entity.Role;
import com.candidatelite.entity.TenantSchema;
import com.candidatelite.entity.User;
import com.candidatelite.exception.ApiException;
import com.candidatelite.security.PasswordHasher;
import com.candidatelite.tenant.TenantSchemaRegistry;
import com.candidatelite.tenant.TenantNames;
import com.candidatelite.tenant.TenantProvisioner;

/**
 * Sign-up: creates the user, a new organization (decision D-040) and its tenant schema.
 *
 * <p>Provisioning is a small state machine (decision D-042): the tenant schema is migrated by
 * Flyway on its own connections, so it cannot share one transaction with the control-plane rows.
 * <ol>
 *   <li>control-plane transaction: user, organization (PROVISIONING), registry row, ADMIN membership;</li>
 *   <li>CREATE SCHEMA db&lt;organization id&gt;;</li>
 *   <li>migrate the tenant schema, verify ownership and register it;</li>
 *   <li>control-plane transaction: organization and registry ACTIVE.</li>
 * </ol>
 * If step 2-4 fails, everything done so far is undone and the request fails with 500.
 */
public class SignupService {

    private static final Logger LOG = LoggerFactory.getLogger(SignupService.class);

    public record SignupCommand(String username, String email, String fullName, String password,
                                String organizationName) {
    }

    public record SignupResult(UserView user, MembershipSummary membership) {
    }

    private record Provisioning(UUID userId, UUID tenantId, String schemaName, UserView user) {
    }

    private final SessionFactory controlPlane;
    private final UserDao users;
    private final OrganizationDao organizations;
    private final TenantSchemaDao tenantSchemaDao;
    private final com.candidatelite.dao.MembershipDao memberships;
    private final PasswordHasher hasher;
    private final TenantProvisioner provisioner;
    private final TenantSchemaRegistry tenantSchemas;
    private final AuditService audit;

    public SignupService(SessionFactory controlPlane, UserDao users, OrganizationDao organizations,
                         TenantSchemaDao tenantSchemaDao, com.candidatelite.dao.MembershipDao memberships,
                         PasswordHasher hasher, TenantProvisioner provisioner,
                         TenantSchemaRegistry tenantSchemas, AuditService audit) {
        this.controlPlane = controlPlane;
        this.users = users;
        this.organizations = organizations;
        this.tenantSchemaDao = tenantSchemaDao;
        this.memberships = memberships;
        this.hasher = hasher;
        this.provisioner = provisioner;
        this.tenantSchemas = tenantSchemas;
        this.audit = audit;
    }

    public SignupResult signup(SignupCommand cmd) {
        String passwordHash = hasher.hash(cmd.password()); // slow: before any transaction

        Provisioning p;
        try {
            p = controlPlane.fromTransaction(s -> {
                Map<String, String> conflicts = new LinkedHashMap<>();
                if (users.usernameExists(s, cmd.username())) conflicts.put("username", "Already in use");
                if (users.emailExists(s, cmd.email())) conflicts.put("email", "Already in use");
                if (!conflicts.isEmpty()) {
                    throw ApiException.conflict("Already exists", conflicts);
                }
                User user = new User(cmd.username(), cmd.email(), cmd.fullName(), passwordHash);
                users.persist(s, user);
                Organization org = new Organization(cmd.organizationName(), user.getId());
                organizations.persist(s, org);                    // assigns the id
                String schemaName = TenantNames.schemaName(org.getId());
                tenantSchemaDao.persist(s, new TenantSchema(org.getId(), schemaName, TenantSchemaRegistry.DEFAULT_CONNECTION_REF));
                memberships.persist(s, new Membership(user.getId(), org.getId(), Role.ADMIN, null));
                return new Provisioning(user.getId(), org.getId(), schemaName, UserView.of(user));
            });
        } catch (ApiException e) {
            LOG.info("Sign-up rejected: {} {}", e.status(), e.code());
            throw e;
        } catch (RuntimeException e) {
            // a unique-index race becomes 409; anything else is rethrown and logged as 500
            LOG.debug("Database error while sign-up; checking for a duplicate", e);
            throw ConstraintViolations.toConflict(e).orElseThrow(() -> e);
        }

        boolean schemaCreated = false;
        try {
            LOG.debug("Provisioning schema {} for company {}", p.schemaName(), p.tenantId());
            provisioner.createSchema(p.schemaName());
            schemaCreated = true;
            String version = tenantSchemas.register(p.tenantId(), p.schemaName(), TenantSchemaRegistry.DEFAULT_CONNECTION_REF);
            controlPlane.inTransaction(s -> {
                organizations.findById(s, p.tenantId()).orElseThrow().setStatus(ProvisioningStatus.ACTIVE);
                TenantSchema td = tenantSchemaDao.findById(s, p.tenantId()).orElseThrow();
                td.setStatus(ProvisioningStatus.ACTIVE);
                td.setSchemaVersion(version);
            });
        } catch (RuntimeException e) {
            LOG.error("Provisioning failed for tenant schema {}", p.schemaName(), e);
            compensate(p, schemaCreated);
            audit.recordFor(null, null, AuditAction.SIGNUP, AuditOutcome.FAILURE, "ORGANIZATION", null,
                    Map.of("reason", "PROVISIONING_FAILED"));
            throw new ApiException(500, "PROVISIONING_FAILED", "Could not create the organization. Please try again.");
        }

        LOG.info("Company {} created with schema {} and HR user {}", p.tenantId(), p.schemaName(), p.userId());
        audit.recordFor(p.userId(), p.tenantId(), AuditAction.SIGNUP, AuditOutcome.SUCCESS,
                "ORGANIZATION", p.tenantId().toString(), null);
        return new SignupResult(p.user(), new MembershipSummary(p.tenantId(), cmd.organizationName(), Role.ADMIN));
    }

    /** Best effort; each step is independent so one failure does not stop the others. */
    private void compensate(Provisioning p, boolean schemaCreated) {
        tenantSchemas.unregister(p.tenantId());
        if (schemaCreated) {
            try {
                provisioner.dropSchemaForCompensation(p.schemaName());
            } catch (RuntimeException e) {
                LOG.error("Compensation: could not drop {}", p.schemaName(), e);
            }
        }
        try {
            controlPlane.inTransaction(s -> {
                organizations.findById(s, p.tenantId()).ifPresent(o -> organizations.delete(s, o));
                s.flush();
                users.findById(s, p.userId()).ifPresent(u -> users.delete(s, u));
            });
        } catch (RuntimeException e) {
            LOG.error("Compensation: could not remove control-plane rows for {}", p.schemaName(), e);
        }
    }
}
