package com.candidatelite.service;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.candidatelite.dao.JobDao;
import com.candidatelite.dao.TeamDao;
import com.candidatelite.entity.AuditAction;
import com.candidatelite.entity.AuditOutcome;
import com.candidatelite.entity.Job;
import com.candidatelite.entity.JobStatus;
import com.candidatelite.entity.Team;
import com.candidatelite.exception.ApiException;
import com.candidatelite.tenant.TenantSessions;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Jobs of one company. Only HR creates, opens and closes jobs (security.xml, D-108, D-114). */
public class JobService {

    private static final Logger LOG = LoggerFactory.getLogger(JobService.class);

    private final TenantSessions tenants;
    private final JobDao jobs;
    private final TeamDao teams;
    private final AuditService audit;

    public JobService(TenantSessions tenants, JobDao jobs, TeamDao teams, AuditService audit) {
        this.tenants = tenants;
        this.jobs = jobs;
        this.teams = teams;
        this.audit = audit;
    }

    public List<JobView> list(Actor actor, UUID teamId, JobStatus status) {
        LOG.debug("Listing jobs (team {}, status {})", teamId, status);
        return tenants.fromTransaction(actor.tenantId(), s -> {
            List<UUID> scope = actor.isHr() ? null : teams.teamIdsOf(s, actor.userId());
            if (scope != null && scope.isEmpty()) {
                return List.<JobView>of();
            }
            return jobs.list(s, scope, teamId, status).stream().map(JobView::of).toList();
        });
    }

    public JobView create(Actor actor, String title, UUID teamId) {
        JobView view;
        try {
            view = tenants.fromTransaction(actor.tenantId(), s -> {
                Team team = teams.findById(s, teamId)
                        .orElseThrow(() -> ApiException.validation(Map.of("teamId", "Unknown team")));
                if (jobs.titleExistsInTeam(s, teamId, title)) {
                    throw ApiException.conflict("Already exists",
                            Map.of("title", "This team already has a job with this title"));
                }
                Job job = new Job(title, team, actor.userId());
                jobs.persist(s, job);
                return JobView.of(job);
            });
        } catch (ApiException e) {
            LOG.info("Creating job rejected: {} {}", e.status(), e.code());
            throw e;
        } catch (RuntimeException e) {
            // a unique-index race becomes 409; anything else is rethrown and logged as 500
            LOG.debug("Database error while creating job; checking for a duplicate", e);
            throw ConstraintViolations.toConflict(e).orElseThrow(() -> e);
        }
        LOG.info("Job {} created in team {}", view.id(), teamId);
        audit.record(AuditAction.JOB_CREATE, AuditOutcome.SUCCESS, "JOB", view.id().toString(),
                Map.of("title", title, "teamId", teamId.toString()));
        return view;
    }

    public JobView setStatus(Actor actor, UUID jobId, JobStatus status) {
        JobView view = tenants.fromTransaction(actor.tenantId(), s -> {
            Job job = jobs.findById(s, jobId).orElseThrow(() -> ApiException.notFound("Job not found"));
            job.setStatus(status);
            return JobView.of(job);
        });
        LOG.info("Job {} is now {}", jobId, status);
        audit.record(AuditAction.JOB_STATUS_CHANGE, AuditOutcome.SUCCESS, "JOB", jobId.toString(),
                Map.of("status", status.name()));
        return view;
    }
}
