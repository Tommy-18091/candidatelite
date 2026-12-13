package com.candidatelite.it;

import static com.candidatelite.it.ApiClient.loginBody;
import static com.candidatelite.it.ApiClient.recruiterBody;
import static com.candidatelite.it.ApiClient.signupBody;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * The recruitment core against the deployed app (decisions D-100 to D-113): HR and recruiters,
 * teams, jobs, candidates, applications, search, and the row-level team rule.
 *
 * <p>One company: HR, team 1 with recruiter 1, team 2 with recruiter 2.
 */
class RecruitmentIT {

    private static final String NEW_PASSWORD = TestData.PASSWORD + "-changed";

    private static String sfx;
    private static ApiClient hr;
    private static ApiClient recruiter1;
    private static String recruiter1Name;
    private static String team1;
    private static String team2;
    private static String job1;
    private static String job2;

    @BeforeAll
    static void company() throws Exception {
        sfx = TestData.suffix();
        hr = new ApiClient();
        ApiClient.Response signup = hr.post("/api/auth/signup",
                signupBody("hr_" + sfx, "hr_" + sfx + "@it.test", TestData.orgName(sfx, "Recruit"), TestData.PASSWORD));
        assertEquals(201, signup.status(), signup.body().toString());

        team1 = created(hr.post("/api/teams", Map.of("name", "Engineering " + sfx))).path("id").asText();
        team2 = created(hr.post("/api/teams", Map.of("name", "Sales " + sfx))).path("id").asText();
        job1 = created(hr.post("/api/jobs", Map.of("title", "Java Developer", "teamId", team1))).path("id").asText();
        job2 = created(hr.post("/api/jobs", Map.of("title", "Account Manager", "teamId", team2))).path("id").asText();

        recruiter1Name = "r1_" + sfx;
        recruiter1 = recruiterReady(recruiter1Name, team1);
    }

    // ---------------------------------------------------------------- recruiter accounts

    @Test
    void recruiterMustChangeTheTemporaryPasswordFirst() throws Exception {
        String name = "tmp_" + sfx;
        assertEquals(201, hr.post("/api/org/members", recruiterBody(name, TestData.PASSWORD, List.of(team1))).status());

        ApiClient r = new ApiClient();
        ApiClient.Response login = r.post("/api/auth/login", loginBody(name + "@it.test", TestData.PASSWORD));
        assertEquals(200, login.status());
        assertTrue(login.data().path("user").path("mustChangePassword").asBoolean());

        ApiClient.Response blocked = r.get("/api/candidates");
        assertEquals(403, blocked.status());
        assertEquals("PASSWORD_CHANGE_REQUIRED", blocked.errorCode());
        assertEquals(200, r.get("/api/auth/me").status(), "session endpoints still work");

        ApiClient.Response wrong = r.post("/api/auth/change-password",
                Map.of("currentPassword", "not-the-password", "newPassword", NEW_PASSWORD));
        assertEquals(400, wrong.status());
        assertTrue(wrong.body().path("error").path("fields").has("currentPassword"));

        String before = r.sessionId().orElseThrow();
        ApiClient.Response changed = r.post("/api/auth/change-password",
                Map.of("currentPassword", TestData.PASSWORD, "newPassword", NEW_PASSWORD));
        assertEquals(200, changed.status(), changed.body().toString());
        assertFalse(changed.data().path("user").path("mustChangePassword").asBoolean());
        assertFalse(before.equals(r.sessionId().orElseThrow()), "session id rotated");
        assertEquals(200, r.get("/api/candidates").status());

        assertEquals(401, new ApiClient().post("/api/auth/login", loginBody(name + "@it.test", TestData.PASSWORD)).status());
        ApiClient again = new ApiClient();
        ApiClient.Response relogin = again.post("/api/auth/login", loginBody(name + "@it.test", NEW_PASSWORD));
        assertEquals(200, relogin.status());
        assertFalse(relogin.data().path("user").path("mustChangePassword").asBoolean());
    }

    @Test
    void hrSeesRecruitersWithTheirTeamsAndCanReassignThem() throws Exception {
        String name = "move_" + sfx;
        ApiClient r = recruiterReady(name, team1);
        String userId = r.get("/api/auth/me").data().path("user").path("id").asText();

        JsonNode member = member(userId);
        assertEquals("RECRUITER", member.path("role").asText());
        assertEquals(List.of(team1), ids(member.path("teams")));

        ApiClient.Response moved = hr.put("/api/org/members/" + userId + "/teams", Map.of("teamIds", List.of(team1, team2)));
        assertEquals(200, moved.status(), moved.body().toString());
        assertEquals(2, moved.data().path("teams").size());
        assertEquals(2, r.get("/api/teams").data().size(), "the recruiter now sees both teams");

        String hrId = hr.get("/api/auth/me").data().path("user").path("id").asText();
        assertEquals(404, hr.put("/api/org/members/" + hrId + "/teams", Map.of("teamIds", List.of(team1))).status(),
                "only recruiters have teams");
    }

    // ---------------------------------------------------------------- teams and jobs

    @Test
    void onlyHrCreatesTeamsAndJobsRecruitersOnlyCreateCandidates() throws Exception {
        assertEquals(403, recruiter1.post("/api/teams", Map.of("name", "Rogue " + sfx)).status());
        assertEquals(403, recruiter1.post("/api/jobs", Map.of("title", "Rogue job", "teamId", team1)).status());

        JsonNode team = created(hr.post("/api/teams", Map.of("name", "Data " + sfx)));
        assertEquals(0, team.path("memberCount").asInt(), "HR assigns recruiters separately");
        assertEquals(409, hr.post("/api/teams", Map.of("name", "DATA " + sfx)).status(), "names are unique, any case");
        String teamId = team.path("id").asText();
        JsonNode job = created(hr.post("/api/jobs", Map.of("title", "Data Engineer", "teamId", teamId)));
        assertEquals("OPEN", job.path("status").asText());
        assertEquals(409, hr.post("/api/jobs", Map.of("title", "data engineer", "teamId", teamId)).status());

        ApiClient r = recruiterReady("data_" + sfx, teamId);
        JsonNode c = created(r.post("/api/candidates",
                candidate("Data", "Person", "data_" + sfx, 3, List.of("Python"), teamId, List.of(job.path("id").asText()))));
        assertEquals("APPLIED", c.path("applications").get(0).path("status").asText());
        assertEquals("Recruiter data_" + sfx, c.path("createdByName").asText());
    }

    @Test
    void aRecruiterAlwaysHasAtLeastOneTeam() throws Exception {
        ApiClient.Response noTeam = hr.post("/api/org/members", recruiterBody("none_" + sfx, TestData.PASSWORD, List.of()));
        assertEquals(400, noTeam.status());
        assertTrue(noTeam.body().path("error").path("fields").has("teamIds"));

        String userId = recruiter1.get("/api/auth/me").data().path("user").path("id").asText();
        assertEquals(400, hr.put("/api/org/members/" + userId + "/teams", Map.of("teamIds", List.of())).status());
        assertEquals(List.of(team1), ids(member(userId).path("teams")), "teams unchanged");
    }

    @Test
    void recruiterSeesOnlyTheirOwnTeamsJobs() throws Exception {
        List<String> visibleJobs = ids(recruiter1.get("/api/jobs").data());
        assertTrue(visibleJobs.contains(job1));
        assertFalse(visibleJobs.contains(job2));
        assertEquals(List.of(team1), ids(recruiter1.get("/api/teams").data()));
    }

    @Test
    void onlyHrOpensAndClosesJobsAndAClosedJobCannotBeNewlyLinked() throws Exception {
        String job = created(hr.post("/api/jobs", Map.of("title", "Closing Soon " + sfx, "teamId", team1))).path("id").asText();
        String cid = created(recruiter1.post("/api/candidates",
                candidate("Keep", "Link", "keep_" + sfx, 4, List.of(), team1, List.of(job)))).path("id").asText();

        assertEquals(403, recruiter1.put("/api/jobs/" + job + "/status", Map.of("status", "CLOSED")).status());
        assertEquals("CLOSED", hr.put("/api/jobs/" + job + "/status", Map.of("status", "CLOSED")).data().path("status").asText());

        ApiClient.Response newLink = recruiter1.post("/api/candidates",
                candidate("New", "Link", "newlink_" + sfx, 1, List.of(), team1, List.of(job)));
        assertEquals(400, newLink.status());
        assertTrue(newLink.body().path("error").path("fields").path("jobIds").asText().contains("closed"));

        ApiClient.Response keep = recruiter1.put("/api/candidates/" + cid,
                candidate("Keep", "Link", "keep_" + sfx, 5, List.of(), team1, List.of(job)));
        assertEquals(200, keep.status(), "an existing application stays when the job closes");
        assertEquals(1, keep.data().path("applications").size());
    }

    // ---------------------------------------------------------------- candidates

    @Test
    void candidateCrudWithApplications() throws Exception {
        ApiClient.Response noJob = recruiter1.post("/api/candidates",
                candidate("Asha", "Rao", "asha_" + sfx, 6, List.of("Java"), team1, List.of()));
        assertEquals(400, noJob.status(), "a candidate applies for at least one job");
        assertTrue(noJob.body().path("error").path("fields").has("jobIds"));

        ApiClient.Response create = recruiter1.post("/api/candidates", candidate("Asha", "Rao", "asha_" + sfx, 6,
                List.of("Java", " SQL ", "java"), team1, List.of(job1)));
        assertEquals(201, create.status(), create.body().toString());
        JsonNode c = create.data();
        String id = c.path("id").asText();
        assertEquals("asha_" + sfx + "@cand.test", c.path("email").asText());
        assertEquals(List.of("java", "sql"), texts(c.path("skills")), "skills normalised");
        assertEquals("Java Developer", c.path("applications").get(0).path("jobTitle").asText());

        JsonNode read = recruiter1.get("/api/candidates/" + id).data();
        assertEquals("Rao", read.path("lastName").asText());

        assertEquals(400, recruiter1.put("/api/candidates/" + id,
                candidate("Asha", "Rao", "asha_" + sfx, 6, List.of("java"), team1, List.of())).status(),
                "the last application cannot be removed");

        Map<String, Object> edit = candidate("Asha", "Rao-Iyer", "asha_" + sfx, 7, List.of("java"), team1, List.of(job1));
        ApiClient.Response updated = recruiter1.put("/api/candidates/" + id, edit);
        assertEquals(200, updated.status(), updated.body().toString());
        assertEquals("Rao-Iyer", updated.data().path("lastName").asText());
        assertEquals(1, updated.data().path("applications").size(), "the application is kept");

        ApiClient.Response hrEdit = hr.put("/api/candidates/" + id,
                candidate("Asha", "Rao-Iyer", "asha_" + sfx, 8, List.of("java"), team1, List.of(job1)));
        assertEquals(200, hrEdit.status(), "HR edits too");

        assertEquals(403, recruiter1.delete("/api/candidates/" + id).status(), "only HR deletes");
        assertEquals(204, hr.delete("/api/candidates/" + id).status());
        assertEquals(404, hr.get("/api/candidates/" + id).status());
        assertEquals(404, hr.delete("/api/candidates/" + id).status());
    }

    @Test
    void onlyHrChangesAnApplicationStatus() throws Exception {
        String id = created(recruiter1.post("/api/candidates",
                candidate("Status", "Check", "status_" + sfx, 2, List.of(), team1, List.of(job1)))).path("id").asText();
        String path = "/api/candidates/" + id + "/jobs/" + job1 + "/status";

        assertEquals(403, recruiter1.put(path, Map.of("status", "SELECTED")).status());
        ApiClient.Response ok = hr.put(path, Map.of("status", "INTERVIEW_IN_PROGRESS"));
        assertEquals(200, ok.status(), ok.body().toString());
        assertEquals("INTERVIEW_IN_PROGRESS", ok.data().path("applications").get(0).path("status").asText());
        assertEquals(400, hr.put(path, Map.of("status", "HIRED")).status());
        assertEquals(404, hr.put("/api/candidates/" + id + "/jobs/" + job2 + "/status", Map.of("status", "REJECTED")).status());
    }

    @Test
    void duplicateEmailIsRejectedRegardlessOfCase() throws Exception {
        assertEquals(201, recruiter1.post("/api/candidates", candidate("Dup", "One", "dup_" + sfx, 1, List.of(), team1, List.of(job1))).status());
        Map<String, Object> again = new HashMap<>(candidate("Dup", "Two", "dup_" + sfx, 1, List.of(), team1, List.of(job1)));
        again.put("email", ("DUP_" + sfx + "@CAND.TEST"));
        ApiClient.Response dup = hr.post("/api/candidates", again);
        assertEquals(409, dup.status());
        assertTrue(dup.body().path("error").path("fields").has("email"));
    }

    @Test
    void invalidCandidateIsRejectedWithFieldErrors() throws Exception {
        Map<String, Object> bad = new HashMap<>();
        bad.put("firstName", "");
        bad.put("lastName", "Ok");
        bad.put("email", "not-an-email");
        bad.put("phone", "call me");
        bad.put("yearsOfExperience", 99);
        bad.put("skills", List.of("<script>"));
        bad.put("teamId", "x");
        ApiClient.Response r = hr.post("/api/candidates", bad);
        assertEquals(400, r.status());
        JsonNode fields = r.body().path("error").path("fields");
        for (String f : List.of("firstName", "email", "phone", "yearsOfExperience", "skills", "teamId")) {
            assertTrue(fields.has(f), f + " in " + fields);
        }
        assertEquals(400, hr.post("/api/candidates", Map.of("unknownField", 1)).status());
        assertEquals(404, hr.get("/api/candidates/not-a-uuid").status());
    }

    @Test
    void recruiterSeesOnlyCandidatesOfTheirOwnTeams() throws Exception {
        String other = created(hr.post("/api/candidates",
                candidate("Other", "Team", "other_" + sfx, 3, List.of(), team2, List.of(job2)))).path("id").asText();

        assertEquals(404, recruiter1.get("/api/candidates/" + other).status());
        assertEquals(404, recruiter1.put("/api/candidates/" + other,
                candidate("Other", "Team", "other_" + sfx, 3, List.of(), team1, List.of(job1))).status());
        assertFalse(ids(recruiter1.get("/api/candidates?size=100&email=other_" + sfx).data().path("items")).contains(other));
        assertTrue(ids(hr.get("/api/candidates?size=100&email=other_" + sfx).data().path("items")).contains(other));

        assertEquals(400, recruiter1.post("/api/candidates",
                candidate("Wrong", "Team", "wrong_" + sfx, 3, List.of(), team2, List.of(job2))).status());
        assertEquals(400, recruiter1.post("/api/candidates",
                candidate("Wrong", "Job", "wrongjob_" + sfx, 3, List.of(), team1, List.of(job2))).status());
    }

    @Test
    void hrSearchCombinesCriteriaWithAnd() throws Exception {
        // letters only: candidate names may not contain digits
        String tag = "srch" + TestData.suffix().substring(0, 8).chars()
                .mapToObj(ch -> String.valueOf((char) ('a' + Character.digit(ch, 16)))).reduce("", String::concat);
        String a = created(hr.post("/api/candidates", candidate("Meera", tag, "a_" + tag, 2, List.of("Java", "AWS"), team1, List.of(job1)))).path("id").asText();
        String b = created(hr.post("/api/candidates", candidate("Karan", tag, "b_" + tag, 6, List.of("Java"), team1, List.of(job1)))).path("id").asText();
        String c = created(hr.post("/api/candidates", candidate("Meera", tag, "c_" + tag, 9, List.of("Excel"), team2, List.of(job2)))).path("id").asText();
        hr.put("/api/candidates/" + b + "/jobs/" + job1 + "/status", Map.of("status", "SELECTED"));

        assertEquals(List.of(c, b, a), search("name=" + tag), "newest first");
        assertEquals(List.of(c, a), search("name=meera+" + tag));
        assertEquals(List.of(b, a), search("name=" + tag + "&skill=JAVA"));
        assertEquals(List.of(b), search("name=" + tag + "&skill=java&minExp=3"));
        assertEquals(List.of(b, a), search("name=" + tag + "&maxExp=6&teamId=" + team1));
        assertEquals(List.of(b), search("name=" + tag + "&jobId=" + job1 + "&status=SELECTED"));
        assertEquals(List.of(c), search("name=" + tag + "&email=c_" + tag));
        assertEquals(List.of(), search("name=" + tag + "&skill=java&teamId=" + team2));
        assertEquals(List.of(), search("name=" + tag + "%25"), "% is matched literally");

        JsonNode page = hr.get("/api/candidates?name=" + tag + "&size=2&page=1").data();
        assertEquals(3, page.path("total").asInt());
        assertEquals(List.of(a), ids(page.path("items")));

        assertEquals(400, hr.get("/api/candidates?minExp=abc").status());
        assertEquals(400, hr.get("/api/candidates?status=HIRED").status());
        assertEquals(400, hr.get("/api/candidates?size=500").status());
    }

    @Test
    void anotherCompanyCannotSeeTheseCandidates() throws Exception {
        String id = created(hr.post("/api/candidates",
                candidate("Private", "Person", "private_" + sfx, 1, List.of(), team1, List.of(job1)))).path("id").asText();
        String s2 = TestData.suffix();
        ApiClient otherHr = new ApiClient();
        assertEquals(201, otherHr.post("/api/auth/signup",
                signupBody("hr2_" + s2, "hr2_" + s2 + "@it.test", TestData.orgName(s2, "Other"), TestData.PASSWORD)).status());

        assertEquals(404, otherHr.get("/api/candidates/" + id).status());
        assertEquals(0, otherHr.get("/api/candidates").data().path("total").asInt());
        assertEquals(400, otherHr.post("/api/candidates",
                candidate("X", "Y", "xy_" + s2, 1, List.of(), team1, List.of(job1))).status(), "a team id from another company is unknown");
    }

    // ---------------------------------------------------------------- helpers

    /** Creates a recruiter in {@code teamId}, logs in and changes the temporary password. */
    private static ApiClient recruiterReady(String username, String teamId) throws Exception {
        ApiClient.Response add = hr.post("/api/org/members", recruiterBody(username, TestData.PASSWORD, List.of(teamId)));
        assertEquals(201, add.status(), add.body().toString());
        assertTrue(add.data().path("mustChangePassword").asBoolean());
        ApiClient r = new ApiClient();
        assertEquals(200, r.post("/api/auth/login", loginBody(username + "@it.test", TestData.PASSWORD)).status());
        assertEquals(200, r.post("/api/auth/change-password",
                Map.of("currentPassword", TestData.PASSWORD, "newPassword", NEW_PASSWORD)).status());
        return r;
    }

    private static Map<String, Object> candidate(String first, String last, String emailUser, int years,
                                                 List<String> skills, String teamId, List<String> jobIds) {
        Map<String, Object> m = new HashMap<>();
        m.put("firstName", first);
        m.put("lastName", last);
        m.put("email", emailUser + "@cand.test");
        m.put("phone", "+91 98765 43210");
        m.put("yearsOfExperience", years);
        m.put("skills", skills);
        m.put("currentCompany", "Acme");
        m.put("location", "Chennai");
        m.put("notes", "Met at a job fair.\nFollow up next week.");
        m.put("teamId", teamId);
        m.put("jobIds", jobIds);
        return m;
    }

    private static JsonNode created(ApiClient.Response r) {
        assertEquals(201, r.status(), r.body().toString());
        return r.data();
    }

    private static List<String> search(String query) throws Exception {
        ApiClient.Response r = hr.get("/api/candidates?size=100&" + query);
        assertEquals(200, r.status(), r.body().toString());
        return ids(r.data().path("items"));
    }

    private static JsonNode member(String userId) throws Exception {
        for (JsonNode m : hr.get("/api/org/members").data()) {
            if (m.path("userId").asText().equals(userId)) {
                return m;
            }
        }
        throw new AssertionError("member not listed: " + userId);
    }

    private static List<String> ids(JsonNode array) {
        List<String> out = new ArrayList<>();
        array.forEach(n -> out.add(n.path("id").asText()));
        return out;
    }

    private static List<String> texts(JsonNode array) {
        List<String> out = new ArrayList<>();
        array.forEach(n -> out.add(n.asText()));
        return out;
    }
}
