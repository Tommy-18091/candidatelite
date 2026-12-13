package com.candidatelite.dao;

import java.util.UUID;

import com.candidatelite.entity.ApplicationStatus;

/**
 * Search criteria for the candidate list (decision D-110). Every non-null field becomes one
 * {@code AND} condition; null means "do not filter on this". Values are already validated:
 * text is trimmed, skill is lower-case.
 */
public record CandidateSearch(String name, String email, String phone, String location, String company,
                              String skill, Integer minExperience, Integer maxExperience,
                              UUID teamId, UUID jobId, ApplicationStatus status) {

    public static CandidateSearch all() {
        return new CandidateSearch(null, null, null, null, null, null, null, null, null, null, null);
    }
}
