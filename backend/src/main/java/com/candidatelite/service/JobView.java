package com.candidatelite.service;

import java.time.Instant;
import java.util.UUID;

import com.candidatelite.entity.Job;
import com.candidatelite.entity.JobStatus;

/** A job as listed in the UI. */
public record JobView(UUID id, String title, UUID teamId, String teamName, JobStatus status, Instant createdAt) {

    static JobView of(Job j) {
        return new JobView(j.getId(), j.getTitle(), j.getTeam().getId(), j.getTeam().getName(),
                j.getStatus(), j.getCreatedAt());
    }
}
