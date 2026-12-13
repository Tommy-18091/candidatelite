package com.candidatelite.api;

import static io.restassured.RestAssured.given;

import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.cert.CertificateFactory;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.candidatelite.report.ApiCallLog;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.restassured.RestAssured;
import io.restassured.config.SSLConfig;
import io.restassured.filter.Filter;
import io.restassured.filter.session.SessionFilter;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;

/**
 * Shared setup for the REST Assured API suite (classes named *ApiSpec).
 *
 * <p>Calls the running application at {@code it.base.url} over HTTPS, trusting only the
 * certificate in {@code it.cert} (Tomcat's conf/ssl/candidatelite.crt), never "trust all".
 * Every run signs up new companies named {@code test_…}, so existing data is never touched.
 */
final class Api {

    static final String PASSWORD = "Api-Test-Password-1";
    static final String NEW_PASSWORD = "Api-Test-Password-2";

    private static final ObjectMapper JSON = new ObjectMapper();

    /** Records every call (masked) for the HTML report. */
    private static final Filter RECORDER = (req, res, ctx) -> {
        long start = System.nanoTime();
        Response r = ctx.next(req, res);
        ApiCallLog.add(req.getMethod(), URI.create(req.getURI()).getRawPath()
                        + (URI.create(req.getURI()).getRawQuery() == null ? "" : "?" + URI.create(req.getURI()).getRawQuery()),
                bodyText(req.getBody()), r.statusCode(), r.asString(), (System.nanoTime() - start) / 1_000_000);
        return r;
    };

    static {
        RestAssured.baseURI = System.getProperty("it.base.url", "https://localhost:8443");
        RestAssured.config = RestAssured.config().sslConfig(SSLConfig.sslConfig().trustStore(trustStore()));
    }

    private Api() {
    }

    /** One user with their own session cookie and CSRF token, like one browser. */
    static final class Client {
        private final SessionFilter session = new SessionFilter();
        private String csrf;

        RequestSpecification request() {
            RequestSpecification spec = given().filter(session).filter(RECORDER)
                    .contentType(ContentType.JSON).accept(ContentType.JSON);
            return csrf == null ? spec : spec.header("X-CSRF-Token", csrf);
        }

        /** Without the CSRF header, to prove it is required. */
        RequestSpecification requestWithoutCsrf() {
            return given().filter(session).filter(RECORDER).contentType(ContentType.JSON).accept(ContentType.JSON);
        }

        Response get(String path) {
            return keepCsrf(request().get(path));
        }

        Response post(String path, Object body) {
            return keepCsrf(request().body(json(body)).post(path));
        }

        Response put(String path, Object body) {
            return keepCsrf(request().body(json(body)).put(path));
        }

        Response delete(String path) {
            return keepCsrf(request().delete(path));
        }

        String sessionId() {
            return session.getSessionId();
        }

        private Response keepCsrf(Response r) {
            if (r.contentType() != null && r.contentType().contains("json")) {
                // only a session object carries the token (a list response would give a list of nulls)
                if (r.jsonPath().get("data") instanceof Map<?, ?> data && data.get("csrfToken") instanceof String token) {
                    csrf = token;
                }
            }
            return r;
        }
    }

    // ---- test data ---------------------------------------------------------------------

    static String suffix() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }

    /** Signs up a new company with its HR user; returns the signed-in HR client. */
    static Client newCompany(String label) {
        String s = suffix();
        Client hr = new Client();
        hr.post("/api/auth/signup", signup("hr_" + s, "hr_" + s + "@api.test", "test_" + s + " " + label))
                .then().statusCode(201);
        return hr;
    }

    static Map<String, Object> signup(String username, String email, String company) {
        return Map.of("username", username, "email", email, "fullName", "Test " + username,
                "password", PASSWORD, "organizationName", company);
    }

    static Map<String, Object> login(String email, String password) {
        return Map.of("email", email, "password", password);
    }

    static Map<String, Object> recruiter(String username, List<String> teamIds) {
        return Map.of("email", username + "@api.test", "username", username, "fullName", "Recruiter " + username,
                "temporaryPassword", PASSWORD, "teamIds", teamIds);
    }

    /** HR adds a recruiter; the recruiter logs in and replaces the temporary password. */
    static Client readyRecruiter(Client hr, String teamId) {
        String name = "rec_" + suffix();
        hr.post("/api/org/members", recruiter(name, List.of(teamId))).then().statusCode(201);
        Client r = new Client();
        r.post("/api/auth/login", login(name + "@api.test", PASSWORD)).then().statusCode(200);
        r.post("/api/auth/change-password", Map.of("currentPassword", PASSWORD, "newPassword", NEW_PASSWORD))
                .then().statusCode(200);
        return r;
    }

    static String createTeam(Client hr, String name) {
        return hr.post("/api/teams", Map.of("name", name)).then().statusCode(201).extract().path("data.id");
    }

    static String createJob(Client hr, String title, String teamId) {
        return hr.post("/api/jobs", Map.of("title", title, "teamId", teamId)).then().statusCode(201).extract().path("data.id");
    }

    static Map<String, Object> candidate(String first, String last, String emailUser, String teamId, List<String> jobIds) {
        Map<String, Object> m = new HashMap<>();
        m.put("firstName", first);
        m.put("lastName", last);
        m.put("email", emailUser + "@cand.test");
        m.put("phone", "+91 98765 43210");
        m.put("yearsOfExperience", 4);
        m.put("skills", List.of("Java", "SQL"));
        m.put("currentCompany", "Acme");
        m.put("location", "Chennai");
        m.put("notes", "Created by the API test suite.");
        m.put("teamId", teamId);
        m.put("jobIds", jobIds);
        return m;
    }

    // ---- helpers -----------------------------------------------------------------------

    private static String json(Object body) {
        try {
            return body instanceof String s ? s : JSON.writeValueAsString(body);
        } catch (Exception e) {
            throw new IllegalArgumentException(e);
        }
    }

    private static String bodyText(Object body) {
        return body == null ? "" : body instanceof byte[] b ? new String(b, java.nio.charset.StandardCharsets.UTF_8) : body.toString();
    }

    private static KeyStore trustStore() {
        String cert = System.getProperty("it.cert");
        if (cert == null || cert.isBlank()) {
            throw new IllegalStateException("Set -Dit.cert to Tomcat's conf/ssl/candidatelite.crt");
        }
        try (InputStream in = Files.newInputStream(Path.of(cert))) {
            KeyStore ks = KeyStore.getInstance(KeyStore.getDefaultType());
            ks.load(null, null);
            ks.setCertificateEntry("candidatelite", CertificateFactory.getInstance("X.509").generateCertificate(in));
            return ks;
        } catch (Exception e) {
            throw new IllegalStateException("Cannot read the certificate " + cert, e);
        }
    }
}
