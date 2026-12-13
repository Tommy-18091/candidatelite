package com.candidatelite.service;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.hibernate.SessionFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.candidatelite.dao.MemberSummary;
import com.candidatelite.dao.MembershipDao;
import com.candidatelite.dao.TeamDao;
import com.candidatelite.dao.UserDao;
import com.candidatelite.entity.AuditAction;
import com.candidatelite.entity.AuditOutcome;
import com.candidatelite.entity.Membership;
import com.candidatelite.entity.MembershipStatus;
import com.candidatelite.entity.Role;
import com.candidatelite.entity.TeamMember;
import com.candidatelite.entity.User;
import com.candidatelite.exception.ApiException;
import com.candidatelite.security.PasswordHasher;
import com.candidatelite.tenant.TenantSessions;

/**
 * HR's recruiter management (D-101 to D-103, D-106).
 *
 * <p>A recruiter spans two schemas: the account and membership are in {@code public}, the team
 * assignments in the company schema. There is no transaction across both, so creation writes the
 * control plane first, then the teams, and removes the new account again if the second step fails.
 */
public class RecruiterService {

    private static final Logger LOG = LoggerFactory.getLogger(RecruiterService.class);

    /** HR's form: new account with a temporary password, plus its teams. */
    public record CreateCommand(String email, String username, String fullName, String temporaryPassword,
                                Set<UUID> teamIds) {
    }

    public record TeamRef(UUID id, String name) {
    }

    /** A company member with their teams. */
    public record MemberView(UUID userId, String username, String fullName, String email, Role role,
                             MembershipStatus status, Instant joinedAt, boolean mustChangePassword,
                             List<TeamRef> teams) {
    }

    private final SessionFactory controlPlane;
    private final TenantSessions tenants;
    private final UserDao users;
    private final MembershipDao memberships;
    private final TeamDao teams;
    private final PasswordHasher hasher;
    private final AuditService audit;

    public RecruiterService(SessionFactory controlPlane, TenantSessions tenants, UserDao users,
                            MembershipDao memberships, TeamDao teams, PasswordHasher hasher, AuditService audit) {
        this.controlPlane = controlPlane;
        this.tenants = tenants;
        this.users = users;
        this.memberships = memberships;
        this.teams = teams;
        this.hasher = hasher;
        this.audit = audit;
    }

    /** HR and recruiters of the company, each with their teams. */
    public List<MemberView> list(Actor actor) {
        LOG.debug("Listing members of company {}", actor.tenantId());
        List<MemberSummary> members = controlPlane.fromTransaction(s -> memberships.membersOf(s, actor.tenantId()));
        Set<UUID> ids = members.stream().map(MemberSummary::userId).collect(Collectors.toSet());
        Map<UUID, List<TeamRef>> teamsByUser = tenants.fromTransaction(actor.tenantId(),
                s -> teams.assignmentsOf(s, ids)).stream()
                .collect(Collectors.groupingBy(TeamDao.Assignment::userId,
                        Collectors.mapping(a -> new TeamRef(a.teamId(), a.teamName()), Collectors.toList())));
        return members.stream().map(m -> view(m, teamsByUser.getOrDefault(m.userId(), List.of()))).toList();
    }

    public MemberView create(Actor actor, CreateCommand cmd) {
        requireTeamsExist(actor, cmd.teamIds());
        String hash = hasher.hash(cmd.temporaryPassword()); // slow: outside any transaction

        UUID userId;
        try {
            userId = controlPlane.fromTransaction(s -> {
                if (users.emailExists(s, cmd.email())) {
                    throw ApiException.conflict("Already exists", Map.of("email", "Already in use"));
                }
                if (users.usernameExists(s, cmd.username())) {
                    throw ApiException.conflict("Already exists", Map.of("username", "Already in use"));
                }
                User user = User.withTemporaryPassword(cmd.username(), cmd.email(), cmd.fullName(), hash);
                users.persist(s, user);
                memberships.persist(s, new Membership(user.getId(), actor.tenantId(), Role.RECRUITER, actor.userId()));
                return user.getId();
            });
        } catch (ApiException e) {
            LOG.info("Adding recruiter rejected: {} {}", e.status(), e.code());
            throw e;
        } catch (RuntimeException e) {
            // a unique-index race becomes 409; anything else is rethrown and logged as 500
            LOG.debug("Database error while adding recruiter; checking for a duplicate", e);
            throw ConstraintViolations.toConflict(e).orElseThrow(() -> e);
        }

        try {
            tenants.inTransaction(actor.tenantId(), s -> cmd.teamIds()
                    .forEach(t -> teams.addMember(s, new TeamMember(t, userId, actor.userId()))));
        } catch (RuntimeException e) {
            LOG.error("Team assignment failed for new recruiter {}; removing the account again", userId, e);
            removeAccount(userId, actor.tenantId());
            throw e;
        }
        LOG.info("Recruiter {} added to {} team(s) with a temporary password", userId, cmd.teamIds().size());
        audit.record(AuditAction.MEMBER_ADD, AuditOutcome.SUCCESS, "USER", userId.toString(),
                Map.of("role", Role.RECRUITER.name(), "teams", cmd.teamIds().size()));
        return find(actor, userId);
    }

    /** Replaces a recruiter's teams. Only recruiters of this company (404 otherwise). */
    public MemberView setTeams(Actor actor, UUID userId, Set<UUID> teamIds) {
        boolean isRecruiterHere = controlPlane.fromTransaction(s -> memberships.find(s, userId, actor.tenantId())
                .map(m -> m.getRole() == Role.RECRUITER).orElse(false));
        if (!isRecruiterHere) {
            LOG.info("Team change refused: user {} is not a recruiter of this company", userId);
            throw ApiException.notFound("Recruiter not found");
        }
        requireTeamsExist(actor, teamIds);
        tenants.inTransaction(actor.tenantId(), s -> {
            teams.removeAllMembershipsOf(s, userId);
            s.flush();
            teamIds.forEach(t -> teams.addMember(s, new TeamMember(t, userId, actor.userId())));
        });
        LOG.info("Recruiter {} now in {} team(s)", userId, teamIds.size());
        audit.record(AuditAction.MEMBER_TEAMS_UPDATE, AuditOutcome.SUCCESS, "USER", userId.toString(),
                Map.of("teams", teamIds.size()));
        return find(actor, userId);
    }

    private void requireTeamsExist(Actor actor, Set<UUID> teamIds) {
        int found = tenants.fromTransaction(actor.tenantId(), s -> teams.findByIds(s, teamIds).size());
        if (found != teamIds.size()) {
            throw ApiException.validation(Map.of("teamIds", "Unknown team"));
        }
    }

    private MemberView find(Actor actor, UUID userId) {
        return list(actor).stream().filter(m -> m.userId().equals(userId)).findFirst()
                .orElseThrow(() -> ApiException.notFound("Recruiter not found"));
    }

    /** Compensation for a failed creation; nothing references the new account yet. */
    private void removeAccount(UUID userId, UUID tenantId) {
        try {
            controlPlane.inTransaction(s -> {
                memberships.find(s, userId, tenantId).ifPresent(m -> memberships.delete(s, m));
                s.flush();
                users.findById(s, userId).ifPresent(u -> users.delete(s, u));
            });
        } catch (RuntimeException e) {
            LOG.error("Could not remove recruiter account {} after a failed creation", userId, e);
        }
    }

    private static MemberView view(MemberSummary m, List<TeamRef> teams) {
        return new MemberView(m.userId(), m.username(), m.fullName(), m.email(), m.role(), m.status(),
                m.joinedAt(), m.mustChangePassword(), teams);
    }
}
