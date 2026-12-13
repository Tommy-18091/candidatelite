package com.candidatelite.api;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** GET/POST /api/candidates, GET/PUT/DELETE /api/candidates/{id}, PUT .../jobs/{jobId}/status. */
class CandidatesApiSpec {

    private static Api.Client hr;
    private static Api.Client recruiter;
    private static String team;
    private static String job;
    private static String otherTeam;
    private static String otherJob;

    @BeforeAll
    static void company() {
        hr = Api.newCompany("Candidates");
        team = Api.createTeam(hr, "Engineering");
        job = Api.createJob(hr, "Java Developer", team);
        otherTeam = Api.createTeam(hr, "Sales");
        otherJob = Api.createJob(hr, "Account Manager", otherTeam);
        recruiter = Api.readyRecruiter(hr, team);
    }

    private static String create(Api.Client who, String emailUser, String teamId, String jobId) {
        return who.post("/api/candidates", Api.candidate("Asha", "Rao", emailUser, teamId, List.of(jobId)))
                .then().statusCode(201).extract().path("data.id");
    }

    @Test
    void recruiterAddsACandidateWhoAppliesForAJob() {
        String email = "asha_" + Api.suffix();
        recruiter.post("/api/candidates", Api.candidate("Asha", "Rao", email, team, List.of(job)))
                .then().statusCode(201)
                .body("data.email", equalTo(email + "@cand.test"))
                .body("data.skills", contains("java", "sql"))
                .body("data.applications", hasSize(1))
                .body("data.applications[0].jobTitle", equalTo("Java Developer"))
                .body("data.applications[0].status", equalTo("APPLIED"));
    }

    @Test
    void aCandidateMustApplyForAtLeastOneJob() {
        recruiter.post("/api/candidates", Api.candidate("No", "Job", "nojob_" + Api.suffix(), team, List.of()))
                .then().statusCode(400).body("error.fields", hasKey("jobIds"));
    }

    @Test
    void invalidCandidateFieldsAreReportedOneByOne() {
        Map<String, Object> bad = new java.util.HashMap<>(Api.candidate("", "Ok", "x", "not-a-uuid", List.of(job)));
        bad.put("email", "not-an-email");
        bad.put("phone", "call me");
        bad.put("yearsOfExperience", 99);
        hr.post("/api/candidates", bad).then().statusCode(400).body("error.code", equalTo("VALIDATION_FAILED"))
                .body("error.fields", hasKey("firstName")).body("error.fields", hasKey("email"))
                .body("error.fields", hasKey("phone")).body("error.fields", hasKey("yearsOfExperience"))
                .body("error.fields", hasKey("teamId"));
    }

    @Test
    void duplicateCandidateEmailReturns409() {
        String email = "dup_" + Api.suffix();
        create(recruiter, email, team, job);
        hr.post("/api/candidates", Api.candidate("Other", "Person", email.toUpperCase(), team, List.of(job)))
                .then().statusCode(409).body("error.fields", hasKey("email"));
    }

    @Test
    void readUpdateAndDeleteACandidate() {
        String id = create(recruiter, "crud_" + Api.suffix(), team, job);
        recruiter.get("/api/candidates/" + id).then().statusCode(200).body("data.lastName", equalTo("Rao"));

        Map<String, Object> edit = Api.candidate("Asha", "Rao-Iyer", "crud2_" + Api.suffix(), team, List.of(job));
        recruiter.put("/api/candidates/" + id, edit).then().statusCode(200).body("data.lastName", equalTo("Rao-Iyer"));

        recruiter.delete("/api/candidates/" + id).then().statusCode(403);   // only HR deletes
        hr.delete("/api/candidates/" + id).then().statusCode(204);
        hr.get("/api/candidates/" + id).then().statusCode(404);
    }

    @Test
    void onlyHrMovesAnApplicationThroughTheStages() {
        String id = create(recruiter, "stage_" + Api.suffix(), team, job);
        String path = "/api/candidates/" + id + "/jobs/" + job + "/status";
        recruiter.put(path, Map.of("status", "SELECTED")).then().statusCode(403);
        hr.put(path, Map.of("status", "INTERVIEW_IN_PROGRESS")).then().statusCode(200)
                .body("data.applications[0].status", equalTo("INTERVIEW_IN_PROGRESS"));
        hr.put(path, Map.of("status", "SELECTED")).then().statusCode(200);
        hr.put(path, Map.of("status", "HIRED")).then().statusCode(400);
    }

    @Test
    void searchCombinesFiltersWithAnd() {
        String tag = "srch" + Api.suffix().replaceAll("[0-9]", "");
        String a = hr.post("/api/candidates", Api.candidate("Meera", tag, "a_" + Api.suffix(), team, List.of(job)))
                .then().statusCode(201).extract().path("data.id");
        String b = hr.post("/api/candidates", Api.candidate("Karan", tag, "b_" + Api.suffix(), otherTeam, List.of(otherJob)))
                .then().statusCode(201).extract().path("data.id");
        hr.get("/api/candidates?name=" + tag).then().statusCode(200).body("data.total", equalTo(2));
        hr.get("/api/candidates?name=" + tag + "&teamId=" + team).then().body("data.items.id", contains(a));
        hr.request().queryParam("name", "meera " + tag).queryParam("skill", "JAVA").get("/api/candidates")
                .then().statusCode(200).body("data.items.id", contains(a));
        hr.get("/api/candidates?name=" + tag + "&jobId=" + otherJob).then().body("data.items.id", contains(b));
        hr.get("/api/candidates?minExp=abc").then().statusCode(400);
    }

    @Test
    void recruiterSeesOnlyCandidatesOfTheirTeams() {
        String hidden = create(hr, "hidden_" + Api.suffix(), otherTeam, otherJob);
        recruiter.get("/api/candidates/" + hidden).then().statusCode(404);
        recruiter.get("/api/candidates?size=100").then().statusCode(200).body("data.items.id", not(hasItem(hidden)));
        recruiter.post("/api/candidates", Api.candidate("Wrong", "Team", "wrong_" + Api.suffix(), otherTeam, List.of(otherJob)))
                .then().statusCode(400);
    }

    @Test
    void closedJobsTakeNoNewApplications() {
        String closing = Api.createJob(hr, "Closing Soon", team);
        hr.put("/api/jobs/" + closing + "/status", Map.of("status", "CLOSED")).then().statusCode(200);
        recruiter.post("/api/candidates", Api.candidate("Late", "Applicant", "late_" + Api.suffix(), team, List.of(closing)))
                .then().statusCode(400).body("error.fields", hasKey("jobIds"));
    }
}
