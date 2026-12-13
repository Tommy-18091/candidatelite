package com.candidatelite.dao;

import java.time.Instant;
import java.util.UUID;

import com.candidatelite.entity.MembershipStatus;
import com.candidatelite.entity.Role;

/** A member of an organization, as shown to its admins. */
public record MemberSummary(UUID userId, String username, String fullName, String email,
                            Role role, MembershipStatus status, Instant joinedAt, boolean mustChangePassword) {
}
