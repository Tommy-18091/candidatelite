package com.candidatelite.it;

import static com.candidatelite.it.ApiClient.loginBody;
import static com.candidatelite.it.ApiClient.signupBody;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.http.HttpRequest;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Sign-up, login, session, CSRF, logout and lockout through the full stack:
 * HttpClient -> Tomcat -> filters -> Camel -> dispatcher -> controller -> service -> DAO -> PostgreSQL.
 */
class AuthFlowIT {

    private static String sfx;
    private static String username;
    private static String email;
    private static UUID userId;

    @BeforeAll
    static void signUpOnce() throws Exception {
        sfx = TestData.suffix();
        username = "u_" + sfx;
        email = username + "@it.test";
        ApiClient c = new ApiClient();
        ApiClient.Response r = c.post("/api/auth/signup",
                signupBody(username, email, TestData.orgName(sfx, "Auth"), TestData.PASSWORD));
        assertEquals(201, r.status(), r.body().toString());
        userId = UUID.fromString(r.data().path("user").path("id").asText());
    }

    @Test
    void signupCreatesUserTenantSessionAndAuditEntry() throws Exception {
        String s = TestData.suffix();
        ApiClient c = new ApiClient();
        ApiClient.Response r = c.post("/api/auth/signup",
                signupBody("u_" + s, "u_" + s + "@it.test", TestData.orgName(s, "Signup"), TestData.PASSWORD));

        assertEquals(201, r.status());
        assertEquals("ADMIN", r.data().path("activeTenant").path("role").asText());
        assertFalse(r.data().path("csrfToken").asText().isEmpty());
        assertTrue(r.data().path("user").path("passwordHash").isMissingNode(), "hash must never be returned");

        String setCookie = r.raw().headers().firstValue("Set-Cookie").orElse("");
        assertTrue(setCookie.contains("HttpOnly"), setCookie);
        assertTrue(setCookie.contains("SameSite=Lax"), setCookie);

        String tenantId = r.data().path("activeTenant").path("tenantId").asText();
        assertTrue(TestData.schemaExists("db" + tenantId.replace("-", "")), "schema is db + organization id");
        assertEquals(200, c.get("/api/auth/me").status());

        ApiClient.Response audit = c.get("/api/audit-logs");
        assertEquals(200, audit.status());
        assertEquals("SIGNUP", audit.data().path("items").get(0).path("action").asText());
    }

    @Test
    void invalidSignupReturns400WithFieldErrors() throws Exception {
        ApiClient.Response r = new ApiClient().post("/api/auth/signup",
                Map.of("username", "x", "email", "nope", "fullName", "", "password", "1", "organizationName", ""));
        assertEquals(400, r.status());
        assertEquals("VALIDATION_FAILED", r.errorCode());
        assertEquals(5, r.body().path("error").path("fields").size());
    }

    @Test
    void malformedJsonAndUnknownFieldsReturn400() throws Exception {
        ApiClient c = new ApiClient();
        assertEquals(400, c.post("/api/auth/login", "{not json").status());
        assertEquals(400, c.post("/api/auth/login", Map.of("email", "a@it.test", "password", "b", "role", "ADMIN")).status());
    }

    @Test
    void duplicateSignupReturns409() throws Exception {
        ApiClient.Response r = new ApiClient().post("/api/auth/signup",
                signupBody(username.toUpperCase(), email, TestData.orgName(sfx, "Auth"), TestData.PASSWORD));
        assertEquals(409, r.status());
        assertEquals(2, r.body().path("error").path("fields").size(), "username and email; org names may repeat");
        assertFalse(r.body().path("error").path("fields").has("organizationName"));
    }

    @Test
    void validLoginEstablishesSessionAndRegeneratesId() throws Exception {
        ApiClient c = new ApiClient();
        ApiClient.Response first = c.post("/api/auth/login", loginBody(email, TestData.PASSWORD));
        assertEquals(200, first.status());
        assertEquals(username, first.data().path("user").path("username").asText());
        assertEquals("ADMIN", first.data().path("activeTenant").path("role").asText());
        String firstId = c.sessionId().orElseThrow();

        assertEquals(200, c.post("/api/auth/login", loginBody(email.toUpperCase(), TestData.PASSWORD)).status());
        assertNotEquals(firstId, c.sessionId().orElseThrow(), "session id must change on login");
        assertTrue(TestData.auditActions(userId).contains("LOGIN_SUCCESS:SUCCESS:"));
    }

    @Test
    void invalidPasswordReturns401AndIsAudited() throws Exception {
        ApiClient.Response r = new ApiClient().post("/api/auth/login", loginBody(email, "Wrong-Password-1"));
        assertEquals(401, r.status());
        assertEquals("Invalid email or password", r.body().path("error").path("message").asText());
        assertTrue(TestData.auditActions(userId).contains("LOGIN_FAILURE:FAILURE:BAD_PASSWORD"));
    }

    @Test
    void unknownUserGetsTheSame401() throws Exception {
        ApiClient.Response r = new ApiClient().post("/api/auth/login", loginBody("nobody_" + sfx + "@it.test", "Whatever-123"));
        assertEquals(401, r.status());
        assertEquals("Invalid email or password", r.body().path("error").path("message").asText());
    }

    @Test
    void loginAcceptsOnlyAnEmailAddress() throws Exception {
        ApiClient.Response byUsername = new ApiClient().post("/api/auth/login", loginBody(username, TestData.PASSWORD));
        assertEquals(400, byUsername.status(), "a username is not accepted as login");
        assertEquals("VALIDATION_FAILED", byUsername.errorCode());
        assertTrue(byUsername.body().path("error").path("fields").has("email"));
        assertEquals(400, new ApiClient().post("/api/auth/login",
                Map.of("identifier", email, "password", TestData.PASSWORD)).status(), "old field name is rejected");
    }

    @Test
    void unauthenticatedRequestsReturn401() throws Exception {
        ApiClient c = new ApiClient();
        assertEquals(401, c.get("/api/auth/me").status());
        assertEquals(401, c.get("/api/audit-logs").status());
        assertEquals(401, c.post("/api/auth/change-password", Map.of("currentPassword", "x", "newPassword", "y")).status());
    }

    @Test
    void forgedOrExpiredSessionCookieIsRejected() throws Exception {
        ApiClient c = new ApiClient();
        c.setSessionId("0123456789ABCDEF0123456789ABCDEF");
        ApiClient.Response r = c.get("/api/auth/me");
        assertEquals(401, r.status());
        assertEquals("UNAUTHENTICATED", r.errorCode());
    }

    @Test
    void logoutInvalidatesSession() throws Exception {
        ApiClient c = new ApiClient();
        assertEquals(200, c.post("/api/auth/login", loginBody(email, TestData.PASSWORD)).status());
        String oldSession = c.sessionId().orElseThrow();

        assertEquals(204, c.post("/api/auth/logout", null).status());
        assertEquals(401, c.get("/api/auth/me").status());

        ApiClient replay = new ApiClient();
        replay.setSessionId(oldSession);
        assertEquals(401, replay.get("/api/auth/me").status(), "old session id must be dead");
        assertTrue(TestData.auditActions(userId).contains("LOGOUT:SUCCESS:"));
    }

    @Test
    void stateChangingRequestsRequireCsrfToken() throws Exception {
        ApiClient c = new ApiClient();
        assertEquals(200, c.post("/api/auth/login", loginBody(email, TestData.PASSWORD)).status());
        ApiClient.Response r = c.post("/api/auth/logout", null, false);
        assertEquals(403, r.status());
        assertEquals("CSRF_TOKEN_INVALID", r.errorCode());
        assertEquals(200, c.get("/api/auth/me").status(), "session still valid after rejected request");
    }

    @Test
    void accountLocksAfterFiveFailedAttempts() throws Exception {
        String s = TestData.suffix();
        String user = "lock_" + s;
        assertEquals(201, new ApiClient().post("/api/auth/signup",
                signupBody(user, user + "@it.test", TestData.orgName(s, "Lock"), TestData.PASSWORD)).status());
        ApiClient c = new ApiClient();
        for (int i = 0; i < 5; i++) {
            assertEquals(401, c.post("/api/auth/login", loginBody(user + "@it.test", "Wrong-Password-1")).status());
        }
        assertEquals(401, c.post("/api/auth/login", loginBody(user + "@it.test", TestData.PASSWORD)).status(),
                "correct password is refused while locked");
    }

    @Test
    void requestHeadersAreNotEchoedAndUnknownPathsAre404() throws Exception {
        ApiClient c = new ApiClient();
        ApiClient.Response r = c.send(HttpRequest.newBuilder(java.net.URI.create(ApiClient.BASE_URL + "/api/health"))
                .header("X-Secret-Probe", "leak-me").GET(), false);
        assertEquals(200, r.status());
        List<String> names = r.raw().headers().map().keySet().stream().map(String::toLowerCase).toList();
        assertFalse(names.contains("x-secret-probe"));
        assertTrue(names.contains("x-request-id"));
        assertEquals(404, c.get("/api/does-not-exist").status());
        assertEquals(405, c.post("/api/health", "{}").status());
    }
}
