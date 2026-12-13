package com.candidatelite.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

/**
 * A recruiter's membership in a team (a recruiter may be in several teams, D-106).
 * Table {@code team_members}; {@code user_id} is public.users.id without a foreign key.
 */
@Entity
@Table(name = "team_members")
public class TeamMember {

    @EmbeddedId
    private TeamMemberId id;

    @Column(name = "added_by", nullable = false, updatable = false)
    private UUID addedBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected TeamMember() {
    }

    public TeamMember(UUID teamId, UUID userId, UUID addedBy) {
        this.id = new TeamMemberId(teamId, userId);
        this.addedBy = addedBy;
    }

    @PrePersist
    void prePersist() {
        createdAt = Instant.now();
    }

    public TeamMemberId getId() { return id; }
    public UUID getAddedBy() { return addedBy; }
    public Instant getCreatedAt() { return createdAt; }
}
