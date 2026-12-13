package com.candidatelite.dao;

import java.util.Optional;
import java.util.UUID;

import org.hibernate.Session;

import com.candidatelite.entity.Organization;

/** Persistence for {@link Organization}. */
public class OrganizationDao {

    public Optional<Organization> findById(Session s, UUID id) {
        return Optional.ofNullable(s.get(Organization.class, id));
    }

    public void persist(Session s, Organization organization) {
        s.persist(organization);
    }

    public void delete(Session s, Organization organization) {
        s.remove(organization);
    }
}
