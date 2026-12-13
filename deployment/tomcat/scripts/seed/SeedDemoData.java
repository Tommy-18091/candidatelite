import java.io.IOException;
import java.io.InputStream;
import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.cert.CertificateFactory;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;

/**
 * Loads demo data through the public API (same validation and audit as the UI).
 * Run with scripts/seed-demo-data.sh once Tomcat is started. Plain JDK only: java.net.http
 * plus a tiny JSON writer/reader at the bottom, so it runs on the bundled Java runtime.
 *
 * <p>Creates one company with an HR user, three teams, four jobs, three recruiters (temporary
 * password already changed) and six candidates with applications in different statuses.
 * If the demo company already exists it only prints the logins again.
 */
public class SeedDemoData {

    static final String APP_URL = System.getenv().getOrDefault("APP_URL", "https://localhost:8443");
    static final String PASSWORD = "Demo-Password-1"; // demo only; every seeded user ends up with it
    static final String HR_EMAIL = "priya@brightpath.example";

    public static void main(String[] args) throws Exception {
        if (!new Client().reachable()) {
            fail("The application is not reachable at " + APP_URL + ". Start it: bin/tomcat.sh start");
        }
        if (new Client().send("POST", "/api/auth/login", Map.of("email", HR_EMAIL, "password", PASSWORD)).ok()) {
            printLogins("Demo data is already loaded.");
            return;
        }

        // 1. HR signs up: creates the company and its own database schema.
        Client hr = new Client();
        hr.post("/api/auth/signup", Map.of("organizationName", "Brightpath Talent", "fullName", "Priya Sharma",
                "username", "priya.hr", "email", HR_EMAIL, "password", PASSWORD));

        // 2. Teams and jobs (HR only).
        Map<String, String> teams = new LinkedHashMap<>();
        for (String name : List.of("Engineering", "Sales", "Design")) {
            teams.put(name, hr.post("/api/teams", Map.of("name", name)).id());
        }
        Map<String, String> jobs = new LinkedHashMap<>();
        String[][] jobRows = {{"Java Developer", "Engineering"}, {"Frontend Developer", "Engineering"},
                              {"Account Manager", "Sales"}, {"UX Designer", "Design"}};
        for (String[] j : jobRows) {
            jobs.put(j[0], hr.post("/api/jobs", Map.of("title", j[0], "teamId", teams.get(j[1]))).id());
        }

        // 3. Recruiters: HR gives a temporary password, the recruiter changes it at first sign-in.
        Map<String, Client> recruiters = new LinkedHashMap<>();
        Object[][] recruiterRows = {
                {"arjun.r", "Arjun Mehta", "arjun@brightpath.example", List.of("Engineering")},
                {"meera.r", "Meera Nair", "meera@brightpath.example", List.of("Sales", "Design")},
                {"karthik.r", "Karthik Iyer", "karthik@brightpath.example", List.of("Engineering", "Design")}};
        String temporary = "Temp-" + PASSWORD;
        for (Object[] r : recruiterRows) {
            List<String> teamIds = new ArrayList<>();
            for (Object t : (List<?>) r[3]) {
                teamIds.add(teams.get((String) t));
            }
            hr.post("/api/org/members", Map.of("username", r[0], "fullName", r[1], "email", r[2],
                    "temporaryPassword", temporary, "teamIds", teamIds));
            Client recruiter = new Client();
            recruiter.post("/api/auth/login", Map.of("email", r[2], "password", temporary));
            recruiter.post("/api/auth/change-password", Map.of("currentPassword", temporary, "newPassword", PASSWORD));
            recruiters.put((String) r[0], recruiter);
        }

        // 4. Candidates, added by a recruiter of their team; each applies for at least one job.
        Object[][] candidateRows = {
                {"arjun.r", "Engineering", List.of("Java Developer"), "Ananya", "Krishnan", 5,
                        List.of("Java", "Hibernate", "PostgreSQL"), "Infosys", "Bengaluru"},
                {"arjun.r", "Engineering", List.of("Java Developer", "Frontend Developer"), "Rahul", "Verma", 3,
                        List.of("Java", "Ember", "JavaScript"), "TCS", "Chennai"},
                {"karthik.r", "Engineering", List.of("Frontend Developer"), "Sneha", "Pillai", 2,
                        List.of("JavaScript", "CSS", "Ember"), "Freshworks", "Chennai"},
                {"karthik.r", "Design", List.of("UX Designer"), "Vikram", "Rao", 7,
                        List.of("Figma", "User Research"), "Zoho", "Hyderabad"},
                {"meera.r", "Sales", List.of("Account Manager"), "Divya", "Menon", 4,
                        List.of("B2B Sales", "CRM"), "HubSpot", "Mumbai"},
                {"meera.r", "Design", List.of("UX Designer"), "Farhan", "Ali", 1,
                        List.of("Illustration", "Figma"), null, "Pune"}};
        Map<String, String> candidateIds = new LinkedHashMap<>();
        for (Object[] c : candidateRows) {
            List<String> jobIds = new ArrayList<>();
            for (Object title : (List<?>) c[2]) {
                jobIds.add(jobs.get((String) title));
            }
            String first = (String) c[3], last = (String) c[4];
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("firstName", first);
            body.put("lastName", last);
            body.put("email", first.toLowerCase() + "." + last.toLowerCase() + "@mail.example");
            body.put("phone", "+91 98765 43210");
            body.put("yearsOfExperience", c[5]);
            body.put("skills", c[6]);
            body.put("currentCompany", c[7]);
            body.put("location", c[8]);
            body.put("teamId", teams.get((String) c[1]));
            body.put("jobIds", jobIds);
            candidateIds.put(first, recruiters.get((String) c[0]).post("/api/candidates", body).id());
        }

        // 5. HR moves some applications forward (only HR changes an application's status).
        String[][] statusRows = {{"Ananya", "Java Developer", "INTERVIEW_IN_PROGRESS"},
                                 {"Rahul", "Frontend Developer", "REJECTED"},
                                 {"Vikram", "UX Designer", "SELECTED"},
                                 {"Divya", "Account Manager", "INTERVIEW_IN_PROGRESS"}};
        for (String[] s : statusRows) {
            hr.send("PUT", "/api/candidates/" + candidateIds.get(s[0]) + "/jobs/" + jobs.get(s[1]) + "/status",
                    Map.of("status", s[2])).orFail();
        }
        printLogins("Demo data loaded.");
    }

    /** Trusts Tomcat's self-signed certificate (-Dcandidatelite.cert=conf/ssl/candidatelite.crt), and only it. */
    static final SSLContext TLS = trusting(System.getProperty("candidatelite.cert"));

    static SSLContext trusting(String certFile) {
        try {
            if (certFile == null || !Files.exists(Path.of(certFile))) {
                return SSLContext.getDefault(); // a certificate from a public CA
            }
            KeyStore trusted = KeyStore.getInstance(KeyStore.getDefaultType());
            trusted.load(null, null);
            try (InputStream in = Files.newInputStream(Path.of(certFile))) {
                trusted.setCertificateEntry("candidatelite", CertificateFactory.getInstance("X.509").generateCertificate(in));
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

    static void printLogins(String note) {
        System.out.println(note + " Open " + APP_URL + ". Every user's password: " + PASSWORD);
        System.out.println("  HR:         " + HR_EMAIL);
        System.out.println("  Recruiters: arjun@brightpath.example (Engineering)");
        System.out.println("              meera@brightpath.example (Sales, Design)");
        System.out.println("              karthik@brightpath.example (Engineering, Design)");
    }

    static void fail(String message) {
        System.err.println(message);
        System.exit(1);
    }

    /** One browser-like session: keeps the session cookie and sends the CSRF token. */
    static final class Client {
        private final HttpClient http = HttpClient.newBuilder().sslContext(TLS)
                .cookieHandler(new CookieManager()).connectTimeout(Duration.ofSeconds(5)).build();
        private String csrfToken;

        boolean reachable() {
            try {
                return http.send(HttpRequest.newBuilder(URI.create(APP_URL + "/api/health")).build(),
                        HttpResponse.BodyHandlers.discarding()).statusCode() == 200;
            } catch (IOException | InterruptedException e) {
                return false;
            }
        }

        Reply post(String path, Object body) throws Exception {
            return send("POST", path, body).orFail();
        }

        Reply send(String method, String path, Object body) throws Exception {
            HttpRequest.Builder req = HttpRequest.newBuilder(URI.create(APP_URL + path))
                    .header("Content-Type", "application/json")
                    .method(method, HttpRequest.BodyPublishers.ofString(Json.write(body)));
            if (csrfToken != null) {
                req.header("X-CSRF-Token", csrfToken);
            }
            HttpResponse<String> res = http.send(req.build(), HttpResponse.BodyHandlers.ofString());
            Object data = res.body().isBlank() ? null : ((Map<?, ?>) Json.read(res.body())).get("data");
            if (data instanceof Map<?, ?> m && m.get("csrfToken") instanceof String token) {
                csrfToken = token;
            }
            return new Reply(method + " " + path, res.statusCode(), res.body(), data);
        }
    }

    record Reply(String call, int status, String body, Object data) {
        boolean ok() {
            return status >= 200 && status < 300;
        }

        Reply orFail() {
            if (!ok()) {
                fail(call + " failed: " + status + " " + body);
            }
            return this;
        }

        String id() {
            return (String) ((Map<?, ?>) data).get("id");
        }
    }

    /** Just enough JSON for this script: write Map/List/String/Number/Boolean/null, read them back. */
    static final class Json {
        static String write(Object v) {
            if (v == null) {
                return "null";
            }
            if (v instanceof String s) {
                StringBuilder b = new StringBuilder("\"");
                for (char ch : s.toCharArray()) {
                    switch (ch) {
                        case '"' -> b.append("\\\"");
                        case '\\' -> b.append("\\\\");
                        case '\n' -> b.append("\\n");
                        default -> b.append(ch < 0x20 ? String.format("\\u%04x", (int) ch) : String.valueOf(ch));
                    }
                }
                return b.append('"').toString();
            }
            if (v instanceof Map<?, ?> m) {
                List<String> parts = new ArrayList<>();
                m.forEach((k, val) -> parts.add(write(k.toString()) + ":" + write(val)));
                return "{" + String.join(",", parts) + "}";
            }
            if (v instanceof List<?> l) {
                List<String> parts = new ArrayList<>();
                l.forEach(x -> parts.add(write(x)));
                return "[" + String.join(",", parts) + "]";
            }
            return v.toString(); // Number, Boolean
        }

        static Object read(String text) {
            return new Reader(text).value();
        }

        private static final class Reader {
            private final String s;
            private int i;

            Reader(String s) {
                this.s = s;
            }

            Object value() {
                skipSpace();
                char c = s.charAt(i);
                if (c == '{') {
                    Map<String, Object> m = new LinkedHashMap<>();
                    i++;
                    skipSpace();
                    if (s.charAt(i) == '}') { i++; return m; }
                    while (true) {
                        skipSpace();
                        String key = string();
                        skipSpace();
                        i++; // ':'
                        m.put(key, value());
                        skipSpace();
                        if (s.charAt(i++) == '}') return m;
                    }
                }
                if (c == '[') {
                    List<Object> l = new ArrayList<>();
                    i++;
                    skipSpace();
                    if (s.charAt(i) == ']') { i++; return l; }
                    while (true) {
                        l.add(value());
                        skipSpace();
                        if (s.charAt(i++) == ']') return l;
                    }
                }
                if (c == '"') return string();
                int start = i;
                while (i < s.length() && ",}] \n\r\t".indexOf(s.charAt(i)) < 0) i++;
                String word = s.substring(start, i);
                return switch (word) {
                    case "null" -> null;
                    case "true" -> Boolean.TRUE;
                    case "false" -> Boolean.FALSE;
                    default -> Double.valueOf(word);
                };
            }

            private String string() {
                StringBuilder b = new StringBuilder();
                i++; // opening quote
                while (true) {
                    char c = s.charAt(i++);
                    if (c == '"') return b.toString();
                    if (c != '\\') { b.append(c); continue; }
                    char e = s.charAt(i++);
                    switch (e) {
                        case 'n' -> b.append('\n');
                        case 't' -> b.append('\t');
                        case 'r' -> b.append('\r');
                        case 'b' -> b.append('\b');
                        case 'f' -> b.append('\f');
                        case 'u' -> { b.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); i += 4; }
                        default -> b.append(e); // \" \\ \/
                    }
                }
            }

            private void skipSpace() {
                while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
            }
        }
    }
}
