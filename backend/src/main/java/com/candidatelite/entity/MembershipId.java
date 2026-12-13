package com.candidatelite.entity;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** Composite key of {@code user_organizations}. */
@Embeddable
public class MembershipId implements Serializable {

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    protected MembershipId() {
    }

    public MembershipId(UUID userId, UUID organizationId) {
        this.userId = userId;
        this.organizationId = organizationId;
    }

    public UUID getUserId() { return userId; }
    public UUID getOrganizationId() { return organizationId; }

    @Override
    public boolean equals(Object o) {
        return o instanceof MembershipId other
                && Objects.equals(userId, other.userId)
                && Objects.equals(organizationId, other.organizationId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(userId, organizationId);
    }
}
