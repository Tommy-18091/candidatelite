package com.candidatelite.entity;

/** Account status (users.status). LOCKED is a manual lock; temporary lockout uses users.locked_until. */
public enum UserStatus {
    ACTIVE, INACTIVE, LOCKED
}
