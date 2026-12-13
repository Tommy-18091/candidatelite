package com.candidatelite.authentication;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.Collections;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

/**
 * Thin helper over Tomcat's HttpSession: establishes an authenticated session after
 * successful login or sign-up, and reads the verified attributes back.
 */
public final class SessionManager {

    private static final SecureRandom RANDOM = new SecureRandom();

    private SessionManager() {
    }

    /**
     * Creates (or reuses) the session, regenerates its id to prevent session fixation,
     * drops anything left from before, and stores the authenticated identity.
     *
     * @return the new CSRF token
     */
    public static String establish(HttpServletRequest request, UUID userId, UUID activeTenantId,
                                   boolean passwordChangeRequired) {
        HttpSession session = request.getSession(true);
        request.changeSessionId();
        for (String name : Collections.list(session.getAttributeNames())) {
            session.removeAttribute(name);
        }
        String csrfToken = newToken();
        session.setAttribute(SessionKeys.USER_ID, userId);
        session.setAttribute(SessionKeys.AUTHENTICATED, Boolean.TRUE);
        session.setAttribute(SessionKeys.CSRF_TOKEN, csrfToken);
        if (activeTenantId != null) {
            session.setAttribute(SessionKeys.ACTIVE_TENANT_ID, activeTenantId);
        }
        if (passwordChangeRequired) {
            session.setAttribute(SessionKeys.PASSWORD_CHANGE_REQUIRED, Boolean.TRUE);
        }
        return csrfToken;
    }

    public static boolean passwordChangeRequired(HttpSession session) {
        return session != null && Boolean.TRUE.equals(session.getAttribute(SessionKeys.PASSWORD_CHANGE_REQUIRED));
    }

    /** After a password change: new session id (old one becomes useless), flag cleared. */
    public static void passwordChanged(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            request.changeSessionId();
            session.removeAttribute(SessionKeys.PASSWORD_CHANGE_REQUIRED);
        }
    }

    /** The authenticated user id, or null if the session is missing or not authenticated. */
    public static UUID authenticatedUserId(HttpSession session) {
        if (session == null || !Boolean.TRUE.equals(session.getAttribute(SessionKeys.AUTHENTICATED))) {
            return null;
        }
        return session.getAttribute(SessionKeys.USER_ID) instanceof UUID id ? id : null;
    }

    public static UUID activeTenantId(HttpSession session) {
        return session != null && session.getAttribute(SessionKeys.ACTIVE_TENANT_ID) instanceof UUID id ? id : null;
    }

    public static String csrfToken(HttpSession session) {
        return session != null && session.getAttribute(SessionKeys.CSRF_TOKEN) instanceof String t ? t : null;
    }

    private static String newToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
