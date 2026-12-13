package com.candidatelite.controller;

import java.util.UUID;

import com.candidatelite.authentication.SessionManager;
import com.candidatelite.dao.MembershipSummary;
import com.candidatelite.dispatcher.ApiRequest;
import com.candidatelite.dispatcher.ApiResponse;
import com.candidatelite.factory.ControllerFactory;
import com.candidatelite.security.InputValidator;
import com.candidatelite.service.AuthService;
import com.candidatelite.service.MembershipService;
import com.candidatelite.service.SignupService;
import com.candidatelite.service.UserView;

import jakarta.servlet.http.HttpSession;

/** HTTP mapping and validation for sign-up, login, logout, /me and change-password. */
public class AuthController implements ControllerFactory.Registrar {

    public record SignupRequest(String username, String email, String fullName, String password,
                                String organizationName) {
    }

    public record LoginRequest(String email, String password) {
    }

    public record ChangePasswordRequest(String currentPassword, String newPassword) {
    }

    private final AuthService authService;
    private final SignupService signupService;
    private final MembershipService membershipService;

    public AuthController(AuthService authService, SignupService signupService,
                          MembershipService membershipService) {
        this.authService = authService;
        this.signupService = signupService;
        this.membershipService = membershipService;
    }

    @Override
    public void registerTo(ControllerFactory.Builder builder) {
        builder.register("auth.signup", this::signup)
               .register("auth.login", this::login)
               .register("auth.logout", this::logout)
               .register("auth.me", this::me)
               .register("auth.changePassword", this::changePassword);
    }

    ApiResponse signup(ApiRequest request) throws Exception {
        SignupRequest body = request.bodyAs(SignupRequest.class);
        InputValidator v = new InputValidator();
        String username = v.username("username", body.username());
        String email = v.email("email", body.email());
        String fullName = v.text("fullName", body.fullName(), 1, 100);
        String password = v.newPassword("password", body.password(), username);
        String orgName = v.organizationName("organizationName", body.organizationName());
        v.throwIfInvalid();

        SignupService.SignupResult result = signupService.signup(
                new SignupService.SignupCommand(username, email, fullName, password, orgName));
        UUID tenantId = result.membership().tenantId();
        String csrf = SessionManager.establish(request.servletRequest(), result.user().id(), tenantId, false);
        return ApiResponse.created(new SessionView(result.user(), result.membership(), csrf));
    }

    ApiResponse login(ApiRequest request) throws Exception {
        LoginRequest body = request.bodyAs(LoginRequest.class);
        InputValidator v = new InputValidator();
        String email = v.email("email", body.email());
        String password = v.loginPassword("password", body.password());
        v.throwIfInvalid();

        AuthService.LoginResult result = authService.login(email, password);
        UUID tenantId = result.membership().tenantId();
        String csrf = SessionManager.establish(request.servletRequest(), result.user().id(), tenantId,
                result.user().mustChangePassword());
        authService.recordLoginSuccess(result.user().id(), tenantId);
        return ApiResponse.ok(new SessionView(result.user(), result.membership(), csrf));
    }

    ApiResponse logout(ApiRequest request) {
        HttpSession session = request.servletRequest().getSession(false);
        if (session != null) {
            authService.recordLogout(request.userId(), SessionManager.activeTenantId(session));
            session.invalidate();
        }
        return ApiResponse.noContent();
    }

    ApiResponse me(ApiRequest request) {
        HttpSession session = request.servletRequest().getSession(false);
        return ApiResponse.ok(currentSession(session, request.userId()));
    }

    ApiResponse changePassword(ApiRequest request) throws Exception {
        ChangePasswordRequest body = request.bodyAs(ChangePasswordRequest.class);
        UserView me = authService.getUser(request.userId());
        InputValidator v = new InputValidator();
        String current = v.loginPassword("currentPassword", body.currentPassword());
        String next = v.newPassword("newPassword", body.newPassword(), me.username());
        v.throwIfInvalid();

        authService.changePassword(me.id(), current, next);
        SessionManager.passwordChanged(request.servletRequest());
        return ApiResponse.ok(currentSession(request.servletRequest().getSession(false), me.id()));
    }

    /** Re-reads the membership, so a session whose company access was removed shows no company. */
    private SessionView currentSession(HttpSession session, UUID userId) {
        UserView user = authService.getUser(userId);
        UUID tenantId = SessionManager.activeTenantId(session);
        MembershipSummary active = tenantId == null ? null
                : membershipService.findActive(userId, tenantId).orElse(null);
        return new SessionView(user, active, SessionManager.csrfToken(session));
    }
}
