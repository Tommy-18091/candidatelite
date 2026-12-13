package com.candidatelite.tenant;

import java.util.UUID;

import com.candidatelite.entity.Role;

/** The verified tenant of the current request and the user's role in it. */
public record TenantInfo(UUID tenantId, Role role) {
}
