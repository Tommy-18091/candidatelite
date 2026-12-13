package com.candidatelite.entity;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** Primary key of {@link CandidateJob}: (candidate, job). One application per job. */
@Embeddable
public class CandidateJobId implements Serializable {

    private static final long serialVersionUID = 1L;

    @Column(name = "candidate_id", nullable = false)
    private UUID candidateId;

    @Column(name = "job_id", nullable = false)
    private UUID jobId;

    protected CandidateJobId() {
    }

    public CandidateJobId(UUID candidateId, UUID jobId) {
        this.candidateId = candidateId;
        this.jobId = jobId;
    }

    @Override
    public boolean equals(Object o) {
        return this == o || (o instanceof CandidateJobId other
                && Objects.equals(candidateId, other.candidateId) && Objects.equals(jobId, other.jobId));
    }

    @Override
    public int hashCode() {
        return Objects.hash(candidateId, jobId);
    }
}
