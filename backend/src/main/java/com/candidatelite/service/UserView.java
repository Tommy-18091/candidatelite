package com.candidatelite.service;

import java.util.UUID;

import com.candidatelite.entity.User;

/**
 * Public profile of a user (never includes the password hash or lockout state).
 * {@code mustChangePassword} tells the UI to show only the change-password screen (D-102).
 */
public record UserView(UUID id, String username, String email, String fullName, boolean mustChangePassword) {

    public static UserView of(User u) {
        return new UserView(u.getId(), u.getUsername(), u.getEmail(), u.getFullName(), u.isMustChangePassword());
    }
}
