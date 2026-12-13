package com.candidatelite.dao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.candidatelite.entity.ApplicationStatus;

class CandidateQueryTest {

    @Test
    void noCriteriaForHrMeansNoWhereClause() {
        CandidateQuery q = CandidateQuery.of(CandidateSearch.all(), null);
        assertEquals("", q.where());
        assertTrue(q.parameters().isEmpty());
    }

    @Test
    void recruiterScopeIsAlwaysTheFirstCondition() {
        List<UUID> teams = List.of(UUID.randomUUID());
        CandidateQuery q = CandidateQuery.of(CandidateSearch.all(), teams);
        assertEquals(" where t.id in :scopeTeams", q.where());
        assertEquals(teams, q.parameters().get("scopeTeams"));
    }

    @Test
    void everyCriterionIsAnAndConditionWithABindParameter() {
        UUID team = UUID.randomUUID();
        UUID job = UUID.randomUUID();
        CandidateSearch s = new CandidateSearch("Ann", "ann@", "98", "Pune", "Acme", "java", 2, 5, team, job,
                ApplicationStatus.SELECTED);
        CandidateQuery q = CandidateQuery.of(s, null);

        // 10 conditions joined by 9 "and", plus 2 "and" inside the exists() sub-query
        assertEquals(11, q.where().split(" and ", -1).length - 1);
        assertTrue(q.where().contains("lower(concat(c.firstName, ' ', c.lastName)) like :name escape '!'"));
        assertTrue(q.where().contains("array_contains(c.skills, :skill)"));
        assertTrue(q.where().contains("c.yearsOfExperience >= :minExp"));
        assertTrue(q.where().contains("c.yearsOfExperience <= :maxExp"));
        assertTrue(q.where().contains("t.id = :teamId"));
        assertTrue(q.where().contains("exists (select 1 from CandidateJob a where a.candidate = c"
                + " and a.job.id = :jobId and a.status = :status)"));
        assertEquals("%ann%", q.parameters().get("name"));
        assertEquals("%acme%", q.parameters().get("company"));
        assertEquals((short) 2, q.parameters().get("minExp"));
        assertEquals(ApplicationStatus.SELECTED, q.parameters().get("status"));
    }

    @Test
    void userInputNeverBecomesPartOfTheQueryText() {
        String attack = "x' or 1=1 --";
        CandidateQuery q = CandidateQuery.of(
                new CandidateSearch(attack, attack, null, null, null, null, null, null, null, null, null), null);
        assertFalse(q.where().contains(attack));
        assertEquals("%x' or 1=1 --%", q.parameters().get("name"));
    }

    @Test
    void likeWildcardsInInputAreMatchedLiterally() {
        assertEquals("50!%!_off!!", CandidateQuery.escapeLike("50%_off!"));
        CandidateQuery q = CandidateQuery.of(
                new CandidateSearch("50%", null, null, null, null, null, null, null, null, null, null), null);
        assertEquals("%50!%%", q.parameters().get("name"));
    }

    @Test
    void statusWithoutJobMatchesAnyApplication() {
        CandidateQuery q = CandidateQuery.of(new CandidateSearch(null, null, null, null, null, null, null, null,
                null, null, ApplicationStatus.REJECTED), null);
        assertEquals(" where exists (select 1 from CandidateJob a where a.candidate = c and a.status = :status)",
                q.where());
    }
}
