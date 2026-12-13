package com.candidatelite.dao;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.hibernate.Session;

import com.candidatelite.entity.Job;
import com.candidatelite.entity.JobStatus;

/** Persistence for jobs (tenant schema). Callers own the session. */
public class JobDao {

    public Optional<Job> findById(Session s, UUID id) {
        return s.createSelectionQuery("from Job j join fetch j.team where j.id = :id", Job.class)
                .setParameter("id", id).uniqueResultOptional();
    }

    public List<Job> findByIds(Session s, Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return s.createSelectionQuery("from Job j join fetch j.team where j.id in :ids", Job.class)
                .setParameter("ids", ids).getResultList();
    }

    /**
     * @param scopeTeamIds null = all teams; otherwise only jobs of these teams
     * @param teamId       optional filter
     * @param status       optional filter
     */
    public List<Job> list(Session s, Collection<UUID> scopeTeamIds, UUID teamId, JobStatus status) {
        StringBuilder hql = new StringBuilder("from Job j join fetch j.team t where 1 = 1");
        if (scopeTeamIds != null) hql.append(" and t.id in :scope");
        if (teamId != null) hql.append(" and t.id = :team");
        if (status != null) hql.append(" and j.status = :status");
        hql.append(" order by lower(t.name), lower(j.title)");
        var q = s.createSelectionQuery(hql.toString(), Job.class);
        if (scopeTeamIds != null) q.setParameter("scope", scopeTeamIds);
        if (teamId != null) q.setParameter("team", teamId);
        if (status != null) q.setParameter("status", status);
        return q.getResultList();
    }

    public boolean titleExistsInTeam(Session s, UUID teamId, String title) {
        return s.createSelectionQuery(
                        "select count(j) from Job j where j.team.id = :t and lower(j.title) = :title", Long.class)
                .setParameter("t", teamId)
                .setParameter("title", title.toLowerCase(Locale.ROOT))
                .getSingleResult() > 0;
    }

    public void persist(Session s, Job job) {
        s.persist(job);
    }
}
