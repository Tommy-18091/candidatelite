package com.candidatelite.dao;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.hibernate.Session;

import com.candidatelite.entity.AuditLog;

/** Persistence for {@link AuditLog}. Insert and read only. */
public class AuditLogDao {

    public void persist(Session s, AuditLog log) {
        s.persist(log);
    }

    /** Newest first. Uses index (tenant_id, created_at DESC). */
    public List<AuditEntry> pageForTenant(Session s, UUID tenantId, int page, int size) {
        List<Object[]> rows = s.createSelectionQuery("""
                        select a, u.username
                        from AuditLog a left join User u on u.id = a.userId
                        where a.tenantId = :t
                        order by a.createdAt desc, a.id desc
                        """, Object[].class)
                .setParameter("t", tenantId)
                .setFirstResult(page * size)
                .setMaxResults(size)
                .getResultList();
        return rows.stream().map(r -> toEntry((AuditLog) r[0], (String) r[1])).toList();
    }

    public long countForTenant(Session s, UUID tenantId) {
        return s.createSelectionQuery("select count(a) from AuditLog a where a.tenantId = :t", Long.class)
                .setParameter("t", tenantId)
                .getSingleResult();
    }

    private static AuditEntry toEntry(AuditLog a, String username) {
        Map<String, Object> details = a.getDetails() == null ? Map.of() : a.getDetails();
        Instant created = a.getCreatedAt();
        return new AuditEntry(a.getId(), created, a.getAction(), a.getOutcome(), a.getUserId(), username,
                a.getResourceType(), a.getResourceId(), a.getIpAddress(), details);
    }
}
