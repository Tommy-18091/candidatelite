package com.candidatelite.controller;

import com.candidatelite.dao.MembershipSummary;
import com.candidatelite.service.UserView;

/**
 * Body of the sign-up, login, /me and change-password responses: who is logged in, their company
 * and role ({@code activeTenant}), and the CSRF token the UI must send on state-changing requests.
 */
public record SessionView(UserView user, MembershipSummary activeTenant, String csrfToken) {
}
