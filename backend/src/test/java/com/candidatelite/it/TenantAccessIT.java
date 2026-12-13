package com.candidatelite.it;

import static com.candidatelite.it.ApiClient.loginBody;
import static com.candidatelite.it.ApiClient.recruiterBody;
import static com.candidatelite.it.ApiClient.signupBody;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * Tenant resolution and authorization: two companies with separate schemas, recruiters managed
 * by HR, role checks, and a company that always comes from the session, never from the client.
 */
class TenantAccessIT {

    private static String sfx;
    private static ApiClient adminA;
    private static ApiClient adminB;
    private static String tenantA;
    private static String tenantB;
    private static String userB;

    @BeforeAll
    static void twoOrganizations() throws Exception {
        sfx = TestData.suffix();
        adminA = new ApiClient();
        ApiClient.Response a = adminA.post("/api/auth/signup",
                signupBody("a_" + sfx, "a_" + sfx + "@it.test", TestData.orgName(sfx, "A"), TestData.PASSWORD));
        assertEquals(201, a.status(), a.body().toString());
        tenantA = a.data().path("activeTenant").path("tenantId").asText();

        adminB = new ApiClient();
        userB = "b_" + sfx;
        ApiClient.Response b = adminB.post("/api/auth/signup",
                signupBody(userB, userB + "@it.test", TestData.orgName(sfx, "B"), TestData.PASSWORD));
        assertEquals(201, b.status(), b.body().toString());
        tenantB = b.data().path("activeTenant").path("tenantId").asText();
    }

    @Test
    void eachOrganizationHasItsOwnSchema() throws Exception {
        assertTrue(TestData.schemaExists("db" + tenantA.replace("-", "")));
        assertTrue(TestData.schemaExists("db" + tenantB.replace("-", "")));
    }

    @Test
    void twoCustomersCanUseTheSameOrganizationName() throws Exception {
        String s = TestData.suffix();
        String sameName = TestData.orgName(s, "Shared Name");
        ApiClient.Response first = new ApiClient().post("/api/auth/signup",
                signupBody("x_" + s, "x_" + s + "@it.test", sameName, TestData.PASSWORD));
        ApiClient.Response second = new ApiClient().post("/api/auth/signup",
                signupBody("y_" + s, "y_" + s + "@it.test", sameName.toUpperCase(), TestData.PASSWORD));
        assertEquals(201, first.status(), first.body().toString());
        assertEquals(201, second.status(), second.body().toString());
        String idX = first.data().path("activeTenant").path("tenantId").asText();
        String idY = second.data().path("activeTenant").path("tenantId").asText();
        assertFalse(idX.equals(idY), "separate organizations");
        assertTrue(TestData.schemaExists("db" + idX.replace("-", "")));
        assertTrue(TestData.schemaExists("db" + idY.replace("-", "")));
    }

    @Test
    void auditLogShowsOnlyTheActiveOrganization() throws Exception {
        JsonNode items = adminA.get("/api/audit-logs?size=100").data().path("items");
        assertTrue(items.size() > 0);
        for (JsonNode item : items) {
            assertFalse(tenantB.equals(item.path("resourceId").asText()), "B's events must not appear in A's log");
        }
    }

    @Test
    void recruiterCannotUseHrEndpoints() throws Exception {
        String team = adminA.post("/api/teams", Map.of("name", "Team " + TestData.suffix())).data().path("id").asText();
        String r = "r_" + TestData.suffix();
        assertEquals(201, adminA.post("/api/org/members", recruiterBody(r, TestData.PASSWORD, List.of(team))).status());

        ApiClient recruiter = new ApiClient();
        ApiClient.Response login = recruiter.post("/api/auth/login", loginBody(r + "@it.test", TestData.PASSWORD));
        assertEquals(200, login.status());
        assertEquals("RECRUITER", login.data().path("activeTenant").path("role").asText());
        assertEquals(200, recruiter.post("/api/auth/change-password", Map.of(
                "currentPassword", TestData.PASSWORD, "newPassword", TestData.PASSWORD + "-new")).status());

        ApiClient.Response denied = recruiter.get("/api/audit-logs");
        assertEquals(403, denied.status());
        assertEquals("FORBIDDEN", denied.errorCode());
        assertEquals(403, recruiter.get("/api/org/members").status());
        assertEquals(403, recruiter.post("/api/org/members",
                recruiterBody("x_" + TestData.suffix(), TestData.PASSWORD, List.of(team))).status());
    }

    @Test
    void theCompanyComesFromTheSessionNotFromTheClient() throws Exception {
        // There is no endpoint that takes a company id: A's HR only ever works in A.
        ApiClient.Response me = adminA.get("/api/auth/me");
        assertEquals(tenantA, me.data().path("activeTenant").path("tenantId").asText());
        assertEquals(404, adminA.post("/api/auth/select-tenant", Map.of("tenantId", tenantB)).status(),
                "tenant switching was removed (D-115)");
        String teamInB = adminB.post("/api/teams", Map.of("name", "B only " + sfx)).data().path("id").asText();
        assertFalse(ids(adminA.get("/api/teams").data()).contains(teamInB));
    }

    @Test
    void addRecruiterValidatesInputAndRejectsExistingEmail() throws Exception {
        ApiClient.Response r = adminA.post("/api/org/members", Map.of("email", "new_" + sfx + "@it.test"));
        assertEquals(400, r.status());
        assertTrue(r.body().path("error").path("fields").has("username"));
        assertTrue(r.body().path("error").path("fields").has("temporaryPassword"));
        assertTrue(r.body().path("error").path("fields").has("teamIds"));

        String team = adminA.post("/api/teams", Map.of("name", "Team " + TestData.suffix())).data().path("id").asText();
        Map<String, Object> existing = new HashMap<>(recruiterBody("dup_" + sfx, TestData.PASSWORD, List.of(team)));
        existing.put("email", userB + "@it.test"); // B's HR account already exists
        ApiClient.Response dup = adminA.post("/api/org/members", existing);
        assertEquals(409, dup.status());
        assertEquals("Already in use", dup.body().path("error").path("fields").path("email").asText());

        ApiClient.Response unknownTeam = adminA.post("/api/org/members",
                recruiterBody("t_" + sfx, TestData.PASSWORD, List.of(UUID.randomUUID().toString())));
        assertEquals(400, unknownTeam.status());
    }

    private static java.util.List<String> ids(JsonNode array) {
        java.util.List<String> out = new java.util.ArrayList<>();
        array.forEach(n -> out.add(n.path("id").asText()));
        return out;
    }
}
