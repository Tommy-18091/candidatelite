package com.candidatelite.service;

import java.util.Collection;
import java.util.UUID;

import com.candidatelite.entity.Role;
import com.candidatelite.security.RequestContext;
import com.candidatelite.tenant.TenantContext;
import com.candidatelite.tenant.TenantInfo;

/**
 * Who is calling a tenant service: user, company and role, all taken from the verified
 * request and tenant context (set by the filters), never from the request body.
 */
public record Actor(UUID userId, UUID tenantId, Role role) {

    public static Actor current() {
        TenantInfo tenant = TenantContext.require();
        return new Actor(RequestContext.require().userId(), tenant.tenantId(), tenant.role());
    }

    /** HR (role ADMIN) sees every team; a recruiter only their own teams (D-107). */
    public boolean isHr() {
        return role == Role.ADMIN;
    }

    /** @param myTeamIds null for HR (meaning "all") */
    public static boolean canUseTeam(Collection<UUID> myTeamIds, UUID teamId) {
        return myTeamIds == null || myTeamIds.contains(teamId);
    }
}
