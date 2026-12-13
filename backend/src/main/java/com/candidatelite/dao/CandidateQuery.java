package com.candidatelite.dao;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Turns {@link CandidateSearch} into an HQL {@code WHERE} clause joined by {@code AND}.
 * Only fixed condition fragments are concatenated; every user value is a named bind parameter,
 * so input can never change the query. Kept free of Hibernate types so it is unit-testable.
 *
 * <p>Aliases used by the caller: {@code c} = Candidate, {@code t} = its Team.
 */
public final class CandidateQuery {

    private static final char LIKE_ESCAPE = '!';

    private final String where;
    private final Map<String, Object> parameters;

    private CandidateQuery(String where, Map<String, Object> parameters) {
        this.where = where;
        this.parameters = parameters;
    }

    /**
     * @param scopeTeamIds the teams the caller may see, or null for "all teams" (HR).
     *                     An empty collection is the caller's job (it means no results).
     */
    public static CandidateQuery of(CandidateSearch s, Collection<UUID> scopeTeamIds) {
        List<String> conditions = new ArrayList<>();
        Map<String, Object> params = new LinkedHashMap<>();

        if (scopeTeamIds != null) {
            conditions.add("t.id in :scopeTeams");
            params.put("scopeTeams", scopeTeamIds);
        }
        contains(conditions, params, "lower(concat(c.firstName, ' ', c.lastName))", "name", s.name());
        contains(conditions, params, "lower(c.email)", "email", s.email());
        contains(conditions, params, "c.phone", "phone", s.phone());
        contains(conditions, params, "lower(c.location)", "location", s.location());
        contains(conditions, params, "lower(c.currentCompany)", "company", s.company());
        if (s.skill() != null) {
            conditions.add("array_contains(c.skills, :skill)");
            params.put("skill", s.skill());
        }
        if (s.minExperience() != null) {
            conditions.add("c.yearsOfExperience >= :minExp");
            params.put("minExp", s.minExperience().shortValue());
        }
        if (s.maxExperience() != null) {
            conditions.add("c.yearsOfExperience <= :maxExp");
            params.put("maxExp", s.maxExperience().shortValue());
        }
        if (s.teamId() != null) {
            conditions.add("t.id = :teamId");
            params.put("teamId", s.teamId());
        }
        if (s.jobId() != null || s.status() != null) {
            StringBuilder exists = new StringBuilder(
                    "exists (select 1 from CandidateJob a where a.candidate = c");
            if (s.jobId() != null) {
                exists.append(" and a.job.id = :jobId");
                params.put("jobId", s.jobId());
            }
            if (s.status() != null) {
                exists.append(" and a.status = :status");
                params.put("status", s.status());
            }
            conditions.add(exists.append(')').toString());
        }
        String where = conditions.isEmpty() ? "" : " where " + String.join(" and ", conditions);
        return new CandidateQuery(where, params);
    }

    public String where() {
        return where;
    }

    public Map<String, Object> parameters() {
        return parameters;
    }

    private static void contains(List<String> conditions, Map<String, Object> params,
                                 String expression, String param, String value) {
        if (value == null) {
            return;
        }
        conditions.add(expression + " like :" + param + " escape '" + LIKE_ESCAPE + "'");
        params.put(param, "%" + escapeLike(value.toLowerCase(Locale.ROOT)) + "%");
    }

    /** "50%" must match the text "50%", not "50 anything": escape the LIKE wildcards. */
    static String escapeLike(String value) {
        StringBuilder out = new StringBuilder(value.length());
        for (char ch : value.toCharArray()) {
            if (ch == LIKE_ESCAPE || ch == '%' || ch == '_') {
                out.append(LIKE_ESCAPE);
            }
            out.append(ch);
        }
        return out.toString();
    }
}
