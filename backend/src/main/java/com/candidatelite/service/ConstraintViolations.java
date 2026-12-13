package com.candidatelite.service;

import java.util.Map;
import java.util.Optional;

import org.hibernate.exception.ConstraintViolationException;

import com.candidatelite.exception.ApiException;

/**
 * Turns unique-index violations (for example two sign-ups racing for the same email)
 * into 409 responses. Pre-checks give friendly errors; this covers the race.
 */
final class ConstraintViolations {

    private static final Map<String, String> FIELD_BY_CONSTRAINT = Map.of(
            "ux_users_username_lower", "username",
            "ux_users_email_lower", "email",
            // company schema (db/tenant/V1__company_schema.sql)
            "ux_teams_name_lower", "name",
            "ux_jobs_team_title_lower", "title",
            "ux_candidates_email_lower", "email",
            "candidate_jobs_pkey", "jobIds");

    private ConstraintViolations() {
    }

    static Optional<ApiException> toConflict(Throwable t) {
        for (Throwable c = t; c != null; c = c.getCause()) {
            if (c instanceof ConstraintViolationException cve && cve.getConstraintName() != null) {
                String name = cve.getConstraintName();
                for (Map.Entry<String, String> e : FIELD_BY_CONSTRAINT.entrySet()) {
                    if (name.contains(e.getKey())) {
                        return Optional.of(ApiException.conflict("Already exists",
                                Map.of(e.getValue(), "Already in use")));
                    }
                }
            }
        }
        return Optional.empty();
    }
}
