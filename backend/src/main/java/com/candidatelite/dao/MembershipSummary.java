package com.candidatelite.dao;

import java.util.UUID;

import com.candidatelite.entity.Role;

/** An active membership in an active organization, as shown to its member. */
public record MembershipSummary(UUID tenantId, String organizationName, Role role) {
}
