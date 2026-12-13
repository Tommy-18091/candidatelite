package com.candidatelite.entity;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** Primary key of {@link TeamMember}: (team, user). */
@Embeddable
public class TeamMemberId implements Serializable {

    private static final long serialVersionUID = 1L;

    @Column(name = "team_id", nullable = false)
    private UUID teamId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    protected TeamMemberId() {
    }

    public TeamMemberId(UUID teamId, UUID userId) {
        this.teamId = teamId;
        this.userId = userId;
    }

    public UUID getUserId() { return userId; }

    @Override
    public boolean equals(Object o) {
        return this == o || (o instanceof TeamMemberId other
                && Objects.equals(teamId, other.teamId) && Objects.equals(userId, other.userId));
    }

    @Override
    public int hashCode() {
        return Objects.hash(teamId, userId);
    }
}
