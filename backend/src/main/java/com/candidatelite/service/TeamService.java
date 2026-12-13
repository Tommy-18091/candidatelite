package com.candidatelite.service;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.candidatelite.dao.TeamDao;
import com.candidatelite.entity.AuditAction;
import com.candidatelite.entity.AuditOutcome;
import com.candidatelite.entity.Team;
import com.candidatelite.exception.ApiException;
import com.candidatelite.tenant.TenantSessions;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Teams of one company. Only HR creates teams (security.xml, D-114). */
public class TeamService {

    private static final Logger LOG = LoggerFactory.getLogger(TeamService.class);

    private final TenantSessions tenants;
    private final TeamDao teams;
    private final AuditService audit;

    public TeamService(TenantSessions tenants, TeamDao teams, AuditService audit) {
        this.tenants = tenants;
        this.teams = teams;
        this.audit = audit;
    }

    /** HR: every team. Recruiter: their own teams. */
    public List<TeamView> list(Actor actor) {
        LOG.debug("Listing teams for {}", actor.isHr() ? "HR" : "recruiter " + actor.userId());
        return tenants.fromTransaction(actor.tenantId(), s -> {
            List<Team> visible = actor.isHr() ? teams.findAll(s) : teams.findByIds(s, teams.teamIdsOf(s, actor.userId()));
            Map<UUID, Long> counts = teams.memberCounts(s);
            return visible.stream().map(t -> new TeamView(t.getId(), t.getName(), counts.getOrDefault(t.getId(), 0L)))
                    .toList();
        });
    }

    /** Creates a team (HR only). Recruiters are assigned to it by HR under Settings → Recruiters. */
    public TeamView create(Actor actor, String name) {
        TeamView view;
        try {
            view = tenants.fromTransaction(actor.tenantId(), s -> {
                if (teams.nameExists(s, name)) {
                    throw ApiException.conflict("Already exists", Map.of("name", "A team with this name already exists"));
                }
                Team team = new Team(name, actor.userId());
                teams.persist(s, team);
                return new TeamView(team.getId(), team.getName(), 0);
            });
        } catch (ApiException e) {
            LOG.info("Creating team rejected: {} {}", e.status(), e.code());
            throw e;
        } catch (RuntimeException e) {
            // a unique-index race becomes 409; anything else is rethrown and logged as 500
            LOG.debug("Database error while creating team; checking for a duplicate", e);
            throw ConstraintViolations.toConflict(e).orElseThrow(() -> e);
        }
        LOG.info("Team {} created", view.id());
        audit.record(AuditAction.TEAM_CREATE, AuditOutcome.SUCCESS, "TEAM", view.id().toString(),
                Map.of("name", name));
        return view;
    }
}
