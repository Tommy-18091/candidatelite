package com.candidatelite.authentication;

/** HttpSession attribute names. The session is managed entirely by Tomcat. */
public final class SessionKeys {

    public static final String USER_ID = "USER_ID";
    public static final String AUTHENTICATED = "AUTHENTICATED";
    public static final String ACTIVE_TENANT_ID = "ACTIVE_TENANT_ID";
    public static final String CSRF_TOKEN = "CSRF_TOKEN";
    /** Set while a temporary password has not been changed yet (D-102). */
    public static final String PASSWORD_CHANGE_REQUIRED = "PASSWORD_CHANGE_REQUIRED";

    private SessionKeys() {
    }
}
