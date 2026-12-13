package com.candidatelite.dao;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.hibernate.Session;

import com.candidatelite.entity.Membership;
import com.candidatelite.entity.MembershipId;
import com.candidatelite.entity.MembershipStatus;
import com.candidatelite.entity.ProvisioningStatus;

/** Persistence for {@link Membership} (table user_organizations). */
public class MembershipDao {

    private static final String ACTIVE_SUMMARY = """
            select new com.candidatelite.dao.MembershipSummary(o.id, o.name, m.role)
            from Membership m join Organization o on o.id = m.id.organizationId
            where m.id.userId = :userId
              and m.status = :memberActive
              and o.status = :orgActive
            """;

    public Optional<Membership> find(Session s, UUID userId, UUID organizationId) {
        return Optional.ofNullable(s.get(Membership.class, new MembershipId(userId, organizationId)));
    }

    /** Active memberships of a user in active organizations, ordered by organization name. */
    public List<MembershipSummary> activeForUser(Session s, UUID userId) {
        return s.createSelectionQuery(ACTIVE_SUMMARY + " order by o.name", MembershipSummary.class)
                .setParameter("userId", userId)
                .setParameter("memberActive", MembershipStatus.ACTIVE)
                .setParameter("orgActive", ProvisioningStatus.ACTIVE)
                .getResultList();
    }

    public Optional<MembershipSummary> activeForUserInTenant(Session s, UUID userId, UUID tenantId) {
        return s.createSelectionQuery(ACTIVE_SUMMARY + " and o.id = :tenantId", MembershipSummary.class)
                .setParameter("userId", userId)
                .setParameter("tenantId", tenantId)
                .setParameter("memberActive", MembershipStatus.ACTIVE)
                .setParameter("orgActive", ProvisioningStatus.ACTIVE)
                .uniqueResultOptional();
    }

    public List<MemberSummary> membersOf(Session s, UUID organizationId) {
        return s.createSelectionQuery("""
                        select new com.candidatelite.dao.MemberSummary(
                            u.id, u.username, u.fullName, u.email, m.role, m.status, m.createdAt,
                            u.mustChangePassword)
                        from Membership m join User u on u.id = m.id.userId
                        where m.id.organizationId = :org
                        order by u.username
                        """, MemberSummary.class)
                .setParameter("org", organizationId)
                .getResultList();
    }

    public void persist(Session s, Membership membership) {
        s.persist(membership);
    }

    public void delete(Session s, Membership membership) {
        s.remove(membership);
    }
}
