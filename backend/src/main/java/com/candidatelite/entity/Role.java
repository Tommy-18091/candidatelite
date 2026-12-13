package com.candidatelite.entity;

/**
 * Role of a user in one company (decision D-100). ADMIN = HR, RECRUITER = recruiter.
 * What each may call is defined in security.xml (D-049); the database CHECK matches (ck_user_organizations_role).
 */
public enum Role {
    ADMIN, RECRUITER
}
