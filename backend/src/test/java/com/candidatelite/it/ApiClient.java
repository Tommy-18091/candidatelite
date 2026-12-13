package com.candidatelite.it;

import java.io.IOException;
import java.io.InputStream;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.cert.CertificateFactory;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * One simulated browser: its own cookie jar (JSESSIONID) and remembered CSRF token.
 * Sends real HTTP requests to the application deployed on Tomcat.
 */
final class ApiClient {

    static final String BASE_URL = System.getProperty("it.base.url", "https://localhost:8443");
    /** Trusts exactly the running Tomcat's self-signed certificate (it.cert), nothing more. */
    private static final SSLContext TLS = trusting(System.getProperty("it.cert"));
    private static final ObjectMapper JSON = new ObjectMapper();

    final CookieManager cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
    private final HttpClient http = HttpClient.newBuilder()
            .sslContext(TLS)
            .cookieHandler(cookies)
            .connectTimeout(Duration.ofSeconds(5))
            .build();
    private String csrfToken;

    record Response(int status, JsonNode body, HttpResponse<String> raw) {
        JsonNode data() { return body.path("data"); }
        String errorCode() { return body.path("error").path("code").asText(null); }
    }

    Response get(String path) throws IOException, InterruptedException {
        return send(HttpRequest.newBuilder(uri(path)).GET(), true);
    }

    Response post(String path, Object body) throws IOException, InterruptedException {
        return post(path, body, true);
    }

    Response post(String path, Object body, boolean withCsrf) throws IOException, InterruptedException {
        HttpRequest.BodyPublisher publisher = body == null
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(body instanceof String s ? s : JSON.writeValueAsString(body));
        return send(HttpRequest.newBuilder(uri(path)).POST(publisher)
                .header("Content-Type", "application/json"), withCsrf);
    }

    Response put(String path, Object body) throws IOException, InterruptedException {
        return send(HttpRequest.newBuilder(uri(path))
                .PUT(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body)))
                .header("Content-Type", "application/json"), true);
    }

    Response delete(String path) throws IOException, InterruptedException {
        return send(HttpRequest.newBuilder(uri(path)).DELETE(), true);
    }

    Response send(HttpRequest.Builder builder, boolean withCsrf) throws IOException, InterruptedException {
        if (withCsrf && csrfToken != null) {
            builder.header("X-CSRF-Token", csrfToken);
        }
        HttpResponse<String> raw = http.send(builder.timeout(Duration.ofSeconds(15)).build(),
                HttpResponse.BodyHandlers.ofString());
        JsonNode body = raw.body() == null || raw.body().isBlank() ? JSON.nullNode() : JSON.readTree(raw.body());
        String token = body.path("data").path("csrfToken").asText(null);
        if (token != null) {
            csrfToken = token;
        }
        return new Response(raw.statusCode(), body, raw);
    }

    Optional<String> sessionId() {
        return cookies.getCookieStore().getCookies().stream()
                .filter(c -> c.getName().equals("JSESSIONID")).map(HttpCookie::getValue).findFirst();
    }

    void setSessionId(String value) {
        cookies.getCookieStore().removeAll();
        HttpCookie c = new HttpCookie("JSESSIONID", value);
        c.setPath("/");
        c.setVersion(0);
        cookies.getCookieStore().add(URI.create(BASE_URL), c);
    }

    private static URI uri(String path) {
        return URI.create(BASE_URL + path);
    }

    static Map<String, Object> signupBody(String username, String email, String org, String password) {
        return Map.of("username", username, "email", email, "fullName", "Test " + username,
                "password", password, "organizationName", org);
    }

    static Map<String, Object> loginBody(String email, String password) {
        return Map.of("email", email, "password", password);
    }

    /** HR's "add recruiter" form. */
    static Map<String, Object> recruiterBody(String username, String temporaryPassword, java.util.List<String> teamIds) {
        return Map.of("email", username + "@it.test", "username", username, "fullName", "Recruiter " + username,
                "temporaryPassword", temporaryPassword, "teamIds", teamIds);
    }

    private static SSLContext trusting(String certFile) {
        try {
            if (certFile == null || !Files.exists(Path.of(certFile))) {
                return SSLContext.getDefault();
            }
            KeyStore trusted = KeyStore.getInstance(KeyStore.getDefaultType());
            trusted.load(null, null);
            try (InputStream in = Files.newInputStream(Path.of(certFile))) {
                trusted.setCertificateEntry("candidatelite",
                        CertificateFactory.getInstance("X.509").generateCertificate(in));
            }
            TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            tmf.init(trusted);
            SSLContext ctx = SSLContext.getInstance("TLS");
            ctx.init(null, tmf.getTrustManagers(), null);
            return ctx;
        } catch (Exception e) {
            throw new IllegalStateException("Cannot load certificate " + certFile, e);
        }
    }
}
