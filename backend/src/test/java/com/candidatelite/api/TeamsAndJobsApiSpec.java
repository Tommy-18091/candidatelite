package com.candidatelite.api;

import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.not;

import java.util.Map;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** GET/POST /api/teams, GET/POST /api/jobs and PUT /api/jobs/{id}/status. */
class TeamsAndJobsApiSpec {

    private static Api.Client hr;
    private static Api.Client recruiter;
    private static String team;
    private static String otherTeam;

    @BeforeAll
    static void company() {
        hr = Api.newCompany("Teams");
        team = Api.createTeam(hr, "Engineering");
        otherTeam = Api.createTeam(hr, "Sales");
        recruiter = Api.readyRecruiter(hr, team);
    }

    @Test
    void hrCreatesATeam() {
        hr.post("/api/teams", Map.of("name", "Design")).then().statusCode(201)
                .body("data.name", equalTo("Design")).body("data.memberCount", equalTo(0));
    }

    @Test
    void teamNamesAreUniqueIgnoringCase() {
        hr.post("/api/teams", Map.of("name", "ENGINEERING")).then().statusCode(409).body("error.code", equalTo("CONFLICT"));
    }

    @Test
    void invalidTeamNameReturns400() {
        hr.post("/api/teams", Map.of("name", "")).then().statusCode(400).body("error.fields", hasKey("name"));
    }

    @Test
    void hrSeesAllTeamsRecruiterOnlyTheirOwn() {
        hr.get("/api/teams").then().statusCode(200).body("data.id", hasItem(team)).body("data.id", hasItem(otherTeam));
        recruiter.get("/api/teams").then().statusCode(200).body("data.id", hasItem(team)).body("data.id", not(hasItem(otherTeam)));
    }

    @Test
    void recruiterCannotCreateTeamsOrJobs() {
        recruiter.post("/api/teams", Map.of("name", "Rogue")).then().statusCode(403).body("error.code", equalTo("FORBIDDEN"));
        recruiter.post("/api/jobs", Map.of("title", "Rogue job", "teamId", team)).then().statusCode(403);
    }

    @Test
    void hrCreatesAJobThatStartsOpen() {
        hr.post("/api/jobs", Map.of("title", "Backend Developer", "teamId", team)).then().statusCode(201)
                .body("data.status", equalTo("OPEN")).body("data.teamId", equalTo(team));
    }

    @Test
    void jobTitlesAreUniqueWithinATeam() {
        Api.createJob(hr, "QA Engineer", team);
        hr.post("/api/jobs", Map.of("title", "qa engineer", "teamId", team)).then().statusCode(409);
    }

    @Test
    void jobForAnUnknownTeamIsRejected() {
        hr.post("/api/jobs", Map.of("title", "Ghost", "teamId", "00000000-0000-0000-0000-000000000000"))
                .then().statusCode(400).body("error.fields", hasKey("teamId"));
    }

    @Test
    void recruiterSeesOnlyJobsOfTheirTeams() {
        String mine = Api.createJob(hr, "Visible Job", team);
        String theirs = Api.createJob(hr, "Hidden Job", otherTeam);
        recruiter.get("/api/jobs").then().statusCode(200).body("data.id", hasItem(mine)).body("data.id", not(hasItem(theirs)));
    }

    @Test
    void hrClosesAndReopensAJob() {
        String job = Api.createJob(hr, "Seasonal Role", team);
        hr.put("/api/jobs/" + job + "/status", Map.of("status", "CLOSED")).then().statusCode(200).body("data.status", equalTo("CLOSED"));
        hr.put("/api/jobs/" + job + "/status", Map.of("status", "OPEN")).then().statusCode(200).body("data.status", equalTo("OPEN"));
        hr.put("/api/jobs/" + job + "/status", Map.of("status", "PAUSED")).then().statusCode(400);
        recruiter.put("/api/jobs/" + job + "/status", Map.of("status", "CLOSED")).then().statusCode(403);
    }
}
