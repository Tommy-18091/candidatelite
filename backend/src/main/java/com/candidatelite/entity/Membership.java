package com.candidatelite.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

/** A user's role in an organization. Table {@code user_organizations}. */
@Entity
@Table(name = "user_organizations")
public class Membership {

    @EmbeddedId
    private MembershipId id;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 16)
    private Role role;

    @Enumerated(EnumType.STRING)
    @Column(name = "membership_status", nullable = false, length = 16)
    private MembershipStatus status = MembershipStatus.ACTIVE;

    @Column(name = "added_by", updatable = false)
    private UUID addedBy;

    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    private Instant createdAt;

    protected Membership() {
    }

    public Membership(UUID userId, UUID organizationId, Role role, UUID addedBy) {
        this.id = new MembershipId(userId, organizationId);
        this.role = role;
        this.addedBy = addedBy;
    }

    public MembershipId getId() { return id; }
    public UUID getUserId() { return id.getUserId(); }
    public UUID getOrganizationId() { return id.getOrganizationId(); }
    public Role getRole() { return role; }
    public MembershipStatus getStatus() { return status; }
    public UUID getAddedBy() { return addedBy; }
    public Instant getCreatedAt() { return createdAt; }
}
