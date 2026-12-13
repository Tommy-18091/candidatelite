package com.candidatelite.api;

import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.hasSize;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** GET/POST /api/org/members and PUT /api/org/members/{userId}/teams. */
class RecruitersApiSpec {

    private static Api.Client hr;
    private static String team;
    private static String otherTeam;

    @BeforeAll
    static void company() {
        hr = Api.newCompany("Recruiters");
        team = Api.createTeam(hr, "Engineering");
        otherTeam = Api.createTeam(hr, "Support");
    }

    @Test
    void hrAddsARecruiterWithATemporaryPassword() {
        String name = "new_" + Api.suffix();
        hr.post("/api/org/members", Api.recruiter(name, List.of(team))).then().statusCode(201)
                .body("data.role", equalTo("RECRUITER")).body("data.mustChangePassword", equalTo(true));
        hr.get("/api/org/members").then().statusCode(200).body("data.username", hasItem(name));
    }

    @Test
    void addingARecruiterValidatesEveryField() {
        hr.post("/api/org/members", Map.of("email", "half@api.test")).then().statusCode(400)
                .body("error.fields", hasKey("username")).body("error.fields", hasKey("temporaryPassword"))
                .body("error.fields", hasKey("teamIds"));
    }

    @Test
    void anEmailAlreadyInUseCannotBeAddedAgain() {
        String name = "twice_" + Api.suffix();
        hr.post("/api/org/members", Api.recruiter(name, List.of(team))).then().statusCode(201);
        hr.post("/api/org/members", Api.recruiter(name, List.of(team))).then().statusCode(409)
                .body("error.fields.email", equalTo("Already in use"));
    }

    @Test
    void aNewRecruiterMustChangeThePasswordBeforeWorking() {
        String name = "first_" + Api.suffix();
        hr.post("/api/org/members", Api.recruiter(name, List.of(team))).then().statusCode(201);
        Api.Client r = new Api.Client();
        r.post("/api/auth/login", Api.login(name + "@api.test", Api.PASSWORD)).then().statusCode(200)
                .body("data.user.mustChangePassword", equalTo(true));
        r.get("/api/candidates").then().statusCode(403).body("error.code", equalTo("PASSWORD_CHANGE_REQUIRED"));
        r.post("/api/auth/change-password", Map.of("currentPassword", Api.PASSWORD, "newPassword", Api.NEW_PASSWORD))
                .then().statusCode(200);
        r.get("/api/candidates").then().statusCode(200);
    }

    @Test
    void hrMovesARecruiterToOtherTeams() {
        Api.Client r = Api.readyRecruiter(hr, team);
        String userId = r.get("/api/auth/me").then().extract().path("data.user.id");
        hr.put("/api/org/members/" + userId + "/teams", Map.of("teamIds", List.of(team, otherTeam)))
                .then().statusCode(200).body("data.teams", hasSize(2));
        r.get("/api/teams").then().body("data", hasSize(2));
        hr.put("/api/org/members/" + userId + "/teams", Map.of("teamIds", List.of())).then().statusCode(400);
    }

    @Test
    void recruiterCannotManageMembers() {
        Api.Client r = Api.readyRecruiter(hr, team);
        r.get("/api/org/members").then().statusCode(403);
        r.post("/api/org/members", Api.recruiter("sneaky_" + Api.suffix(), List.of(team))).then().statusCode(403);
    }
}
