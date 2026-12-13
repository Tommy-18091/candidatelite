package com.candidatelite.service;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.hibernate.Session;
import org.hibernate.SessionFactory;

import com.candidatelite.dao.CandidateDao;
import com.candidatelite.dao.CandidateSearch;
import com.candidatelite.dao.JobDao;
import com.candidatelite.dao.TeamDao;
import com.candidatelite.dao.UserDao;
import com.candidatelite.entity.ApplicationStatus;
import com.candidatelite.entity.AuditAction;
import com.candidatelite.entity.AuditOutcome;
import com.candidatelite.entity.Candidate;
import com.candidatelite.entity.CandidateJob;
import com.candidatelite.entity.Job;
import com.candidatelite.entity.Team;
import com.candidatelite.exception.ApiException;
import com.candidatelite.tenant.TenantSessions;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Candidate records of one company: create, read, update, delete, search (D-107 to D-111).
 *
 * <p>Endpoint roles (who may delete, who may change a status) are enforced by security.xml.
 * This class enforces the row-level rule: a recruiter only sees and changes candidates of their
 * own teams, and a candidate outside them is reported as 404 so its existence is not revealed.
 */
public class CandidateService {

    private static final Logger LOG = LoggerFactory.getLogger(CandidateService.class);

    private final TenantSessions tenants;
    private final SessionFactory controlPlane;
    private final CandidateDao candidates;
    private final TeamDao teams;
    private final JobDao jobs;
    private final UserDao users;
    private final AuditService audit;

    public CandidateService(TenantSessions tenants, SessionFactory controlPlane, CandidateDao candidates,
                            TeamDao teams, JobDao jobs, UserDao users, AuditService audit) {
        this.tenants = tenants;
        this.controlPlane = controlPlane;
        this.candidates = candidates;
        this.teams = teams;
        this.jobs = jobs;
        this.users = users;
        this.audit = audit;
    }

    public PageResult<CandidateViews.Summary> search(Actor actor, CandidateSearch criteria, int page, int size) {
        record Page(List<Candidate> rows, long total) {
        }
        Page result = tenants.fromTransaction(actor.tenantId(), s -> {
            List<UUID> scope = scope(s, actor);
            if (scope != null && scope.isEmpty()) {
                return new Page(List.of(), 0);
            }
            return new Page(candidates.search(s, criteria, scope, page, size), candidates.count(s, criteria, scope));
        });
        LOG.debug("Candidate search page {} size {}: {} of {} rows", page, size, result.rows().size(), result.total());
        Map<UUID, String> names = names(result.rows().stream().map(Candidate::getCreatedBy).collect(Collectors.toSet()));
        return new PageResult<>(result.rows().stream().map(c -> CandidateViews.Summary.of(c, names)).toList(),
                page, size, result.total());
    }

    public CandidateViews.Detail get(Actor actor, UUID id) {
        LOG.debug("Loading candidate {}", id);
        Candidate c = tenants.fromTransaction(actor.tenantId(), s -> loadVisible(s, actor, id));
        return detail(c);
    }

    public CandidateViews.Detail create(Actor actor, CandidateInput in) {
        UUID id = save(actor, in, null);
        LOG.info("Candidate {} created in team {} with {} application(s)", id, in.teamId(), in.jobIds().size());
        audit.record(AuditAction.CANDIDATE_CREATE, AuditOutcome.SUCCESS, "CANDIDATE", id.toString(),
                Map.of("teamId", in.teamId().toString(), "jobs", in.jobIds().size()));
        return get(actor, id);
    }

    public CandidateViews.Detail update(Actor actor, UUID id, CandidateInput in) {
        save(actor, in, id);
        LOG.info("Candidate {} updated (team {}, {} application(s))", id, in.teamId(), in.jobIds().size());
        audit.record(AuditAction.CANDIDATE_UPDATE, AuditOutcome.SUCCESS, "CANDIDATE", id.toString(),
                Map.of("teamId", in.teamId().toString(), "jobs", in.jobIds().size()));
        return get(actor, id);
    }

    /** HR only (security.xml). Applications are removed with it (ON DELETE CASCADE / orphan removal). */
    public void delete(Actor actor, UUID id) {
        String email = tenants.fromTransaction(actor.tenantId(), s -> {
            Candidate c = loadVisible(s, actor, id);
            candidates.remove(s, c);
            return c.getEmail();
        });
        LOG.info("Candidate {} deleted", id);
        audit.record(AuditAction.CANDIDATE_DELETE, AuditOutcome.SUCCESS, "CANDIDATE", id.toString(),
                Map.of("email", email));
    }

    /** HR only (security.xml, D-108). */
    public CandidateViews.Detail setApplicationStatus(Actor actor, UUID candidateId, UUID jobId,
                                                      ApplicationStatus status) {
        ApplicationStatus previous = tenants.fromTransaction(actor.tenantId(), s -> {
            Candidate c = loadVisible(s, actor, candidateId);
            CandidateJob application = c.application(jobId)
                    .orElseThrow(() -> ApiException.notFound("This candidate has not applied to that job"));
            ApplicationStatus old = application.getStatus();
            application.setStatus(status);
            return old;
        });
        LOG.info("Application of candidate {} for job {}: {} -> {}", candidateId, jobId, previous, status);
        audit.record(AuditAction.APPLICATION_STATUS_CHANGE, AuditOutcome.SUCCESS, "CANDIDATE",
                candidateId.toString(), Map.of("jobId", jobId.toString(), "from", previous.name(), "to", status.name()));
        return get(actor, candidateId);
    }

    // ---------------------------------------------------------------------------------------

    /** Creates ({@code existingId == null}) or updates a candidate; returns its id. */
    private UUID save(Actor actor, CandidateInput in, UUID existingId) {
        boolean isNew = existingId == null;
        try {
            return tenants.fromTransaction(actor.tenantId(), s -> {
                List<UUID> scope = scope(s, actor);
                Candidate c = isNew ? new Candidate(actor.userId()) : loadVisible(s, actor, existingId);
                Team team = teams.findById(s, in.teamId())
                        .filter(t -> Actor.canUseTeam(scope, t.getId()))
                        .orElseThrow(() -> ApiException.validation(Map.of("teamId", "Unknown team")));
                if (candidates.emailTaken(s, in.email(), isNew ? null : c.getId())) {
                    throw ApiException.conflict("Already exists",
                            Map.of("email", "A candidate with this email already exists"));
                }
                c.apply(in.firstName(), in.lastName(), in.email(), in.phone(), in.yearsOfExperience(), in.skills(),
                        in.currentCompany(), in.location(), in.notes(), team);
                syncApplications(s, actor, scope, c, in.jobIds());
                if (isNew) {
                    candidates.persist(s, c);
                }
                return c.getId();
            });
        } catch (ApiException e) {
            LOG.info("Saving candidate rejected: {} {}", e.status(), e.code());
            throw e;
        } catch (RuntimeException e) {
            // a unique-index race becomes 409; anything else is rethrown and logged as 500
            LOG.debug("Database error while saving candidate; checking for a duplicate", e);
            throw ConstraintViolations.toConflict(e).orElseThrow(() -> e);
        }
    }

    /**
     * Makes the candidate's applications match {@code wanted}: links not in it are removed,
     * existing links are kept (even if the job has closed since), new links need an OPEN job the
     * caller may use.
     */
    private void syncApplications(Session s, Actor actor, Collection<UUID> scope, Candidate c, Set<UUID> wanted) {
        c.retainApplications(wanted);
        Set<UUID> toAdd = new HashSet<>(wanted);
        c.getApplications().forEach(a -> toAdd.remove(a.getJob().getId()));
        if (toAdd.isEmpty()) {
            return;
        }
        List<Job> found = jobs.findByIds(s, toAdd);
        if (found.size() != toAdd.size() || found.stream().anyMatch(j -> !Actor.canUseTeam(scope, j.getTeam().getId()))) {
            throw ApiException.validation(Map.of("jobIds", "Unknown job"));
        }
        for (Job job : found) {
            if (!job.isOpen()) {
                throw ApiException.validation(Map.of("jobIds", "\"" + job.getTitle() + "\" is closed"));
            }
            c.addApplication(job, actor.userId());
        }
    }

    private Candidate loadVisible(Session s, Actor actor, UUID id) {
        List<UUID> scope = scope(s, actor);
        return candidates.findDetailed(s, id)
                .filter(c -> Actor.canUseTeam(scope, c.getTeam().getId()))
                .orElseThrow(() -> {
                    LOG.info("Candidate {} not found or outside the caller's teams", id);
                    return ApiException.notFound("Candidate not found");
                });
    }

    /** null = all teams (HR); otherwise the recruiter's team ids. */
    private List<UUID> scope(Session s, Actor actor) {
        return actor.isHr() ? null : teams.teamIdsOf(s, actor.userId());
    }

    private CandidateViews.Detail detail(Candidate c) {
        return CandidateViews.Detail.of(c, names(Set.of(c.getCreatedBy())));
    }

    /** Creator names live in the control plane (public.users): one query per page. */
    private Map<UUID, String> names(Set<UUID> ids) {
        return controlPlane.fromTransaction(s -> users.fullNames(s, ids));
    }
}
