package com.candidatelite.dao;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.hibernate.Session;

import com.candidatelite.entity.Team;
import com.candidatelite.entity.TeamMember;

/** Persistence for teams and team membership (tenant schema). Callers own the session. */
public class TeamDao {

    /** (user, team) pair used to show each recruiter's teams. */
    public record Assignment(UUID userId, UUID teamId, String teamName) {
    }

    public Optional<Team> findById(Session s, UUID id) {
        return Optional.ofNullable(s.get(Team.class, id));
    }

    public List<Team> findAll(Session s) {
        return s.createSelectionQuery("from Team t order by lower(t.name)", Team.class).getResultList();
    }

    public List<Team> findByIds(Session s, Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return s.createSelectionQuery("from Team t where t.id in :ids order by lower(t.name)", Team.class)
                .setParameter("ids", ids).getResultList();
    }

    public List<UUID> teamIdsOf(Session s, UUID userId) {
        return s.createSelectionQuery("select m.id.teamId from TeamMember m where m.id.userId = :u", UUID.class)
                .setParameter("u", userId).getResultList();
    }

    public List<Assignment> assignmentsOf(Session s, Collection<UUID> userIds) {
        if (userIds.isEmpty()) {
            return List.of();
        }
        return s.createSelectionQuery("""
                        select new com.candidatelite.dao.TeamDao$Assignment(m.id.userId, t.id, t.name)
                        from TeamMember m join Team t on t.id = m.id.teamId
                        where m.id.userId in :users order by lower(t.name)
                        """, Assignment.class)
                .setParameter("users", userIds).getResultList();
    }

    /** team id -> number of recruiters in it. */
    public java.util.Map<UUID, Long> memberCounts(Session s) {
        java.util.Map<UUID, Long> out = new java.util.HashMap<>();
        s.createSelectionQuery("select m.id.teamId, count(m) from TeamMember m group by m.id.teamId", Object[].class)
                .getResultList().forEach(r -> out.put((UUID) r[0], (Long) r[1]));
        return out;
    }

    public boolean nameExists(Session s, String name) {
        return s.createSelectionQuery("select count(t) from Team t where lower(t.name) = :n", Long.class)
                .setParameter("n", name.toLowerCase(Locale.ROOT)).getSingleResult() > 0;
    }

    public void persist(Session s, Team team) {
        s.persist(team);
    }

    public void addMember(Session s, TeamMember member) {
        s.persist(member);
    }

    public int removeAllMembershipsOf(Session s, UUID userId) {
        return s.createMutationQuery("delete from TeamMember m where m.id.userId = :u")
                .setParameter("u", userId).executeUpdate();
    }
}
