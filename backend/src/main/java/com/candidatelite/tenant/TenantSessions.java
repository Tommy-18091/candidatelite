package com.candidatelite.tenant;

import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;

import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.Transaction;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Runs work in one transaction on one company's schema. The tenant id always comes from the
 * verified {@link TenantContext} (via the service's actor), never from the client.
 */
public class TenantSessions {

    private static final Logger LOG = LoggerFactory.getLogger(TenantSessions.class);

    private final SessionFactory tenants;

    public TenantSessions(SessionFactory tenants) {
        this.tenants = tenants;
    }

    public <T> T fromTransaction(UUID tenantId, Function<Session, T> work) {
        try (Session s = tenants.withOptions().tenantIdentifier(tenantId.toString()).openSession()) {
            Transaction tx = s.beginTransaction();
            try {
                T result = work.apply(s);
                tx.commit();
                return result;
            } catch (RuntimeException e) {
                LOG.debug("Rolling back company {} transaction after {}", tenantId, e.getClass().getSimpleName());
                if (tx.isActive()) {
                    tx.rollback();
                }
                throw e;
            }
        }
    }

    public void inTransaction(UUID tenantId, Consumer<Session> work) {
        fromTransaction(tenantId, s -> {
            work.accept(s);
            return null;
        });
    }
}
