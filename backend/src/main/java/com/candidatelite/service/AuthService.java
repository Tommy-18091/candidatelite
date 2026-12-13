package com.candidatelite.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.hibernate.LockMode;
import org.hibernate.SessionFactory;

import com.candidatelite.dao.MembershipDao;
import com.candidatelite.dao.MembershipSummary;
import com.candidatelite.dao.UserDao;
import com.candidatelite.entity.AuditAction;
import com.candidatelite.entity.AuditOutcome;
import com.candidatelite.entity.User;
import com.candidatelite.entity.UserStatus;
import com.candidatelite.exception.ApiException;
import com.candidatelite.security.PasswordHasher;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Authentication against the control plane, by email and password.
 *
 * <p>Every failure returns the same 401 (decision D-044); the real reason goes to the audit
 * log. The slow BCrypt check runs outside any database transaction, so a login never holds a
 * pooled connection while hashing. Lockout (D-045): after {@code maxAttempts} consecutive
 * failures the account is locked for {@code lockDuration}.
 */
public class AuthService {

    private static final Logger LOG = LoggerFactory.getLogger(AuthService.class);

    public static final String INVALID_CREDENTIALS = "Invalid email or password";

    /** Result of a successful login: the user and their one company (one email = one account, D-103). */
    public record LoginResult(UserView user, MembershipSummary membership) {
    }

    private record Snapshot(UUID id, String passwordHash, UserStatus status, boolean locked) {
    }

    private final SessionFactory controlPlane;
    private final UserDao users;
    private final MembershipDao memberships;
    private final PasswordHasher hasher;
    private final AuditService audit;
    private final Clock clock;
    private final int maxAttempts;
    private final Duration lockDuration;

    public AuthService(SessionFactory controlPlane, UserDao users, MembershipDao memberships,
                       PasswordHasher hasher, AuditService audit, Clock clock,
                       int maxAttempts, Duration lockDuration) {
        this.controlPlane = controlPlane;
        this.users = users;
        this.memberships = memberships;
        this.hasher = hasher;
        this.audit = audit;
        this.clock = clock;
        this.maxAttempts = maxAttempts;
        this.lockDuration = lockDuration;
    }

    /** @param email already validated and lower-cased by the controller */
    public LoginResult login(String email, String password) {
        Instant now = clock.instant();

        // 1. Short read transaction
        Snapshot snap = controlPlane.fromTransaction(s -> users.findByEmail(s, email)
                .map(u -> new Snapshot(u.getId(), u.getPasswordHash(), u.getStatus(), u.isTemporarilyLocked(now)))
                .orElse(null));

        // 2. Password check, no connection held
        LOG.debug("Login attempt");
        if (snap == null) {
            hasher.verifyAgainstDummy(password);
            LOG.warn("Login failed: no account with this email");
            throw fail(null, "UNKNOWN_USER");
        }
        if (snap.locked()) {
            hasher.verifyAgainstDummy(password);
            LOG.warn("Login blocked: account {} is temporarily locked after repeated failed attempts", snap.id());
            throw fail(snap.id(), "TEMPORARILY_LOCKED");
        }
        if (!hasher.verify(password, snap.passwordHash())) {
            boolean nowLocked = controlPlane.fromTransaction(s -> {
                User u = s.get(User.class, snap.id(), LockMode.PESSIMISTIC_WRITE);
                u.recordFailedLogin(maxAttempts, now.plus(lockDuration));
                return u.isTemporarilyLocked(now);
            });
            if (nowLocked) {
                LOG.warn("Account {} locked for {} after {} failed logins (possible password guessing)",
                        snap.id(), lockDuration, maxAttempts);
            } else {
                LOG.warn("Login failed: wrong password for account {}", snap.id());
            }
            throw fail(snap.id(), nowLocked ? "BAD_PASSWORD_LOCKED" : "BAD_PASSWORD");
        }
        if (snap.status() != UserStatus.ACTIVE) {
            LOG.warn("Login refused: account {} is {}", snap.id(), snap.status());
            throw fail(snap.id(), "ACCOUNT_" + snap.status());
        }

        // 3. Short write transaction: reset counters, load the company
        record Loaded(UserView user, List<MembershipSummary> active) {
        }
        Loaded loaded = controlPlane.fromTransaction(s -> {
            User u = s.get(User.class, snap.id(), LockMode.PESSIMISTIC_WRITE);
            u.recordSuccessfulLogin(now);
            return new Loaded(UserView.of(u), memberships.activeForUser(s, u.getId()));
        });
        // Exactly one company per account (D-103). Zero: removed from the company. More than one
        // cannot be created through the API; refuse rather than guess (fail closed).
        if (loaded.active().size() != 1) {
            String reason = loaded.active().isEmpty() ? "NO_ACTIVE_MEMBERSHIP" : "MULTIPLE_MEMBERSHIPS";
            LOG.warn("Login refused for account {}: {}", snap.id(), reason);
            audit.recordFor(snap.id(), null, AuditAction.LOGIN_FAILURE, AuditOutcome.DENIED,
                    "USER", snap.id().toString(), Map.of("reason", reason));
            throw ApiException.forbidden(reason, "Your account is not linked to exactly one active company");
        }
        return new LoginResult(loaded.user(), loaded.active().get(0));
    }

    public void recordLoginSuccess(UUID userId, UUID tenantId) {
        LOG.info("User {} signed in to company {}", userId, tenantId);
        audit.recordFor(userId, tenantId, AuditAction.LOGIN_SUCCESS, AuditOutcome.SUCCESS,
                "USER", userId.toString(), null);
    }

    public void recordLogout(UUID userId, UUID tenantId) {
        LOG.info("User {} signed out", userId);
        audit.recordFor(userId, tenantId, AuditAction.LOGOUT, AuditOutcome.SUCCESS,
                "USER", userId.toString(), null);
    }

    /**
     * Changes the caller's password after checking the current one (BCrypt outside the
     * transaction, like login). Clears the temporary-password flag.
     */
    public UserView changePassword(UUID userId, String currentPassword, String newPassword) {
        String storedHash = controlPlane.fromTransaction(s -> users.findById(s, userId)
                .map(User::getPasswordHash)
                .orElseThrow(() -> ApiException.unauthenticated("Authentication required")));
        if (!hasher.verify(currentPassword, storedHash)) {
            LOG.warn("Password change refused for user {}: current password is wrong", userId);
            audit.recordFor(userId, null, AuditAction.PASSWORD_CHANGE, AuditOutcome.FAILURE,
                    "USER", userId.toString(), Map.of("reason", "BAD_CURRENT_PASSWORD"));
            throw ApiException.validation(Map.of("currentPassword", "Current password is not correct"));
        }
        if (hasher.verify(newPassword, storedHash)) {
            LOG.info("Password change refused for user {}: new password equals the current one", userId);
            throw ApiException.validation(Map.of("newPassword", "Must be different from the current password"));
        }
        String newHash = hasher.hash(newPassword);
        UserView view = controlPlane.fromTransaction(s -> {
            User u = s.get(User.class, userId, LockMode.PESSIMISTIC_WRITE);
            u.changePassword(newHash);
            return UserView.of(u);
        });
        audit.recordFor(userId, null, AuditAction.PASSWORD_CHANGE, AuditOutcome.SUCCESS,
                "USER", userId.toString(), null);
        LOG.info("User {} changed the password", userId);
        return view;
    }

    public UserView getUser(UUID userId) {
        return controlPlane.fromTransaction(s -> users.findById(s, userId).map(UserView::of)
                .orElseThrow(() -> ApiException.unauthenticated("Authentication required")));
    }

    /** Used by the authentication filter on every request. */
    public boolean isAccountActive(UUID userId) {
        return controlPlane.fromTransaction(s -> users.findStatus(s, userId)
                .map(st -> st == UserStatus.ACTIVE).orElse(false));
    }

    private ApiException fail(UUID userId, String reason) {
        audit.recordFor(userId, null, AuditAction.LOGIN_FAILURE, AuditOutcome.FAILURE,
                "USER", userId == null ? null : userId.toString(), Map.of("reason", reason));
        return ApiException.unauthenticated(INVALID_CREDENTIALS);
    }
}
