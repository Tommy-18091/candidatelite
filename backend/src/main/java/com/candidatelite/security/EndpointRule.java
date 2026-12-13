package com.candidatelite.security;

import java.util.Set;

import com.candidatelite.entity.Role;

/** One {@code <endpoint>} from security.xml. Empty roles means any member role. */
public record EndpointRule(PathPattern path, String method, AccessLevel access, Set<Role> roles) {

    public EndpointRule {
        roles = Set.copyOf(roles);
        if (!roles.isEmpty() && access != AccessLevel.TENANT) {
            throw new IllegalArgumentException(
                    "roles require access=\"tenant\" on " + method + " " + path.source());
        }
    }

    public boolean allows(Role role) {
        return roles.isEmpty() || roles.contains(role);
    }
}
