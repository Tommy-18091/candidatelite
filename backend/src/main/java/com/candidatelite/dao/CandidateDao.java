package com.candidatelite.dao;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.hibernate.Session;
import org.hibernate.query.SelectionQuery;

import com.candidatelite.entity.Candidate;

/** Persistence and search for candidates (tenant schema). Callers own the session. */
public class CandidateDao {

    /** One page, newest first. {@code scopeTeamIds}: null = all teams. */
    public List<Candidate> search(Session s, CandidateSearch criteria, Collection<UUID> scopeTeamIds,
                                  int page, int size) {
        CandidateQuery q = CandidateQuery.of(criteria, scopeTeamIds);
        SelectionQuery<Candidate> query = s.createSelectionQuery(
                "from Candidate c join fetch c.team t" + q.where() + " order by c.createdAt desc, c.id",
                Candidate.class);
        q.parameters().forEach(query::setParameter);
        return query.setFirstResult(page * size).setMaxResults(size).getResultList();
    }

    public long count(Session s, CandidateSearch criteria, Collection<UUID> scopeTeamIds) {
        CandidateQuery q = CandidateQuery.of(criteria, scopeTeamIds);
        SelectionQuery<Long> query = s.createSelectionQuery(
                "select count(c) from Candidate c join c.team t" + q.where(), Long.class);
        q.parameters().forEach(query::setParameter);
        return query.getSingleResult();
    }

    /** The candidate with team, applications and their jobs loaded. */
    public Optional<Candidate> findDetailed(Session s, UUID id) {
        return s.createSelectionQuery("""
                        from Candidate c join fetch c.team
                        left join fetch c.applications a left join fetch a.job
                        where c.id = :id
                        """, Candidate.class)
                .setParameter("id", id).uniqueResultOptional();
    }

    /** True when another candidate (not {@code exceptId}) already uses this email. */
    public boolean emailTaken(Session s, String email, UUID exceptId) {
        return s.createSelectionQuery(
                        "select count(c) from Candidate c where lower(c.email) = :e and c.id <> :except", Long.class)
                .setParameter("e", email)
                .setParameter("except", exceptId == null ? new UUID(0, 0) : exceptId)
                .getSingleResult() > 0;
    }

    public void persist(Session s, Candidate candidate) {
        s.persist(candidate);
    }

    public void remove(Session s, Candidate candidate) {
        s.remove(candidate);
    }
}
