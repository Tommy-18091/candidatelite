package com.candidatelite.entity;

/**
 * Audited actions. Stored as text without a database CHECK, so a new action needs no migration.
 * A value may never be removed once written: audit rows are append-only (D-053) and Hibernate
 * could not read a row whose action is no longer in this enum.
 */
public enum AuditAction {
    SIGNUP,
    LOGIN_SUCCESS,
    LOGIN_FAILURE,
    LOGOUT,
    MEMBER_ADD,
    MEMBER_TEAMS_UPDATE,
    PASSWORD_CHANGE,
    ACCESS_DENIED,
    CANDIDATE_CREATE,
    CANDIDATE_UPDATE,
    CANDIDATE_DELETE,
    APPLICATION_STATUS_CHANGE,
    TEAM_CREATE,
    JOB_CREATE,
    JOB_STATUS_CHANGE
}
