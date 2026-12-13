package com.candidatelite.service;

import java.util.Optional;
import java.util.UUID;

import org.hibernate.SessionFactory;

import com.candidatelite.dao.MembershipDao;
import com.candidatelite.dao.MembershipSummary;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Membership lookup used on every tenant request (TenantResolutionFilter) and by /me: is this user
 * still an active member of this company, and with which role? Recruiters are created by
 * {@link RecruiterService}.
 */
public class MembershipService {

    private static final Logger LOG = LoggerFactory.getLogger(MembershipService.class);

    private final SessionFactory controlPlane;
    private final MembershipDao memberships;

    public MembershipService(SessionFactory controlPlane, MembershipDao memberships) {
        this.controlPlane = controlPlane;
        this.memberships = memberships;
    }

    public Optional<MembershipSummary> findActive(UUID userId, UUID tenantId) {
        LOG.debug("Checking membership of user {} in company {}", userId, tenantId);
        return controlPlane.fromTransaction(s -> memberships.activeForUserInTenant(s, userId, tenantId));
    }
}
