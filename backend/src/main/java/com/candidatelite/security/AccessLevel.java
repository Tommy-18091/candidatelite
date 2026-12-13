package com.candidatelite.security;

/** How much must be proven before an endpoint can be called. */
public enum AccessLevel {
    /** Anyone. */
    PUBLIC,
    /** A valid authenticated HttpSession. */
    AUTHENTICATED,
    /** A valid session and a verified, active organization membership. */
    TENANT
}
