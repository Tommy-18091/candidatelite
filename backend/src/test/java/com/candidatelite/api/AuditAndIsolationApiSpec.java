package com.candidatelite.api;

import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.not;

import java.util.List;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** GET /api/audit-logs, and that one company can never reach another company's data. */
class AuditAndIsolationApiSpec {

    private static Api.Client companyA;
    private static Api.Client companyB;
    private static String teamA;
    private static String candidateA;

    @BeforeAll
    static void twoCompanies() {
        companyA = Api.newCompany("Alpha");
        companyB = Api.newCompany("Beta");
        teamA = Api.createTeam(companyA, "Engineering");
        String jobA = Api.createJob(companyA, "Developer", teamA);
        candidateA = companyA.post("/api/candidates", Api.candidate("Private", "Person", "private_" + Api.suffix(), teamA, List.of(jobA)))
                .then().statusCode(201).extract().path("data.id");
    }

    @Test
    void hrSeesTheAuditTrailOfTheirCompany() {
        companyA.get("/api/audit-logs?size=100").then().statusCode(200)
                .body("data.items.action", hasItems("SIGNUP", "TEAM_CREATE", "JOB_CREATE", "CANDIDATE_CREATE"))
                .body("data.items.find { it.action == 'SIGNUP' }.outcome", equalTo("SUCCESS"));
    }

    @Test
    void recruiterCannotReadTheAuditTrail() {
        Api.readyRecruiter(companyA, teamA).get("/api/audit-logs").then().statusCode(403);
    }

    @Test
    void anotherCompanyCannotReadThisCandidate() {
        companyB.get("/api/candidates/" + candidateA).then().statusCode(404);
        companyB.get("/api/candidates").then().statusCode(200).body("data.total", equalTo(0));
    }

    @Test
    void anotherCompanyCannotUseThisCompanysTeam() {
        companyB.get("/api/teams").then().statusCode(200).body("data.id", not(hasItem(teamA)));
        companyB.post("/api/jobs", java.util.Map.of("title", "Intruder", "teamId", teamA)).then().statusCode(400);
    }

    @Test
    void eachCompanyAuditTrailIsSeparate() {
        companyB.get("/api/audit-logs?size=100").then().statusCode(200)
                .body("data.items.action", not(hasItem("CANDIDATE_CREATE")));
    }
}
