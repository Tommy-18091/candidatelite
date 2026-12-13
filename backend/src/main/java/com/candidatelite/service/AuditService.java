package com.candidatelite.service;

import java.util.Map;
import java.util.UUID;

import org.hibernate.SessionFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.candidatelite.dao.AuditEntry;
import com.candidatelite.dao.AuditLogDao;
import com.candidatelite.entity.AuditAction;
import com.candidatelite.entity.AuditLog;
import com.candidatelite.entity.AuditOutcome;
import com.candidatelite.security.RequestContext;
import com.candidatelite.tenant.TenantContext;
import com.candidatelite.tenant.TenantInfo;

/**
 * Accounting. Each record is written in its own control-plane transaction, after the
 * business transaction has committed (decision D-052). A failed audit write is logged at
 * ERROR and never fails the user's request.
 */
public class AuditService {

    private static final Logger LOG = LoggerFactory.getLogger(AuditService.class);

    private final SessionFactory controlPlane;
    private final AuditLogDao dao;

    public AuditService(SessionFactory controlPlane, AuditLogDao dao) {
        this.controlPlane = controlPlane;
        this.dao = dao;
    }

    /** Records for the current request's user and tenant. */
    public void record(AuditAction action, AuditOutcome outcome, String resourceType, String resourceId,
                       Map<String, Object> details) {
        RequestContext rc = RequestContext.current();
        TenantInfo tenant = TenantContext.current();
        recordFor(rc == null ? null : rc.userId(), tenant == null ? null : tenant.tenantId(),
                action, outcome, resourceType, resourceId, details);
    }

    /** Records with an explicit user and tenant (login, sign-up, logout: no tenant context yet). */
    public void recordFor(UUID userId, UUID tenantId, AuditAction action, AuditOutcome outcome,
                          String resourceType, String resourceId, Map<String, Object> details) {
        RequestContext rc = RequestContext.current();
        AuditLog entry = new AuditLog(userId, tenantId, action, resourceType, resourceId, outcome,
                rc == null ? null : rc.ipAddress(),
                rc == null ? null : rc.userAgent(),
                rc == null ? null : rc.requestId(),
                details == null || details.isEmpty() ? null : details);
        LOG.debug("Audit {} {} {} {}", action, outcome, resourceType, resourceId);
        try {
            controlPlane.inTransaction(s -> dao.persist(s, entry));
        } catch (RuntimeException e) {
            LOG.error("Audit write failed: action={} outcome={}", action, outcome, e);
        }
    }

    public PageResult<AuditEntry> list(UUID tenantId, int page, int size) {
        return controlPlane.fromTransaction(s -> new PageResult<>(
                dao.pageForTenant(s, tenantId, page, size), page, size, dao.countForTenant(s, tenantId)));
    }
}
