package com.candidatelite.report;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import org.junit.platform.engine.TestExecutionResult;
import org.junit.platform.engine.support.descriptor.ClassSource;
import org.junit.platform.engine.support.descriptor.MethodSource;
import org.junit.platform.launcher.TestExecutionListener;
import org.junit.platform.launcher.TestIdentifier;
import org.junit.platform.launcher.TestPlan;

/**
 * Writes a readable HTML test report (one self-contained page) and a short summary on the console.
 * Registered through META-INF/services, so any JUnit run picks it up, but it only writes when the
 * system property {@code candidatelite.report} names the output file: automated_testcase/run-tests.sh
 * sets it, Maven does not.
 */
public class HtmlReportListener implements TestExecutionListener {

    static final String PROPERTY = "candidatelite.report";

    /** Test class -> {title, what it proves}. */
    private static final Map<String, String[]> ABOUT = Map.ofEntries(
            Map.entry("AuthFlowIT", new String[] {"Sign-up, login and sessions",
                    "Sign-up, login, logout, lockout, session cookies, CSRF and input checks, through the live application over HTTPS."}),
            Map.entry("RecruitmentIT", new String[] {"Teams, jobs, recruiters and candidates",
                    "The recruitment workflow end to end, including who (HR or recruiter) may do what."}),
            Map.entry("TenantAccessIT", new String[] {"Company isolation through the API",
                    "Every company has its own schema, and no request can reach another company's data."}),
            Map.entry("TenantSchemaRoutingIT", new String[] {"Company isolation in the database",
                    "Database sessions see only their company's schema, and pooled connections never leak one."}),
            Map.entry("SecurityPolicyLoaderTest", new String[] {"Security policy (security.xml)",
                    "The access rules load safely (no XML external entities) and deny by default."}),
            Map.entry("PathPatternTest", new String[] {"URL patterns", "Rule paths match exactly the URLs they should."}),
            Map.entry("RouteSecurityConsistencyTest", new String[] {"Routes and rules agree",
                    "Every API route has exactly one security rule, and every rule has a route."}),
            Map.entry("InputValidatorTest", new String[] {"Input validation", "User input is checked and normalised before use."}),
            Map.entry("CandidateQueryTest", new String[] {"Candidate search query",
                    "Search builds SQL with bind parameters only, so user input never becomes SQL."}),
            Map.entry("PasswordHasherTest", new String[] {"Password hashing", "Passwords are stored as salted BCrypt hashes."}),
            Map.entry("UserLockoutTest", new String[] {"Account lockout", "Repeated wrong passwords lock the account for a while."}),
            Map.entry("TenantConnectionProviderTest", new String[] {"Schema switching",
                    "Database connections are pointed at the right company schema and reset afterwards."}),
            Map.entry("TenantNamesTest", new String[] {"Schema names", "Company schema names are always db<company id>."}),
            Map.entry("ControllerFactoryTest", new String[] {"Operation lookup", "API operations resolve to the right controller."}),
            Map.entry("HealthAndRoutingApiSpec", new String[] {"Health check and routing",
                    "GET /api/health, unknown endpoints (404), wrong methods (405), no login (401)."}),
            Map.entry("AuthApiSpec", new String[] {"Authentication API",
                    "POST /api/auth/signup, /login, /logout, /change-password and GET /api/auth/me, with the attacks they must refuse."}),
            Map.entry("TeamsAndJobsApiSpec", new String[] {"Teams and jobs API",
                    "GET/POST /api/teams, GET/POST /api/jobs, PUT /api/jobs/{id}/status."}),
            Map.entry("RecruitersApiSpec", new String[] {"Recruiters API",
                    "GET/POST /api/org/members, PUT /api/org/members/{userId}/teams, and the forced password change."}),
            Map.entry("CandidatesApiSpec", new String[] {"Candidates API",
                    "GET/POST /api/candidates, GET/PUT/DELETE /api/candidates/{id}, PUT /api/candidates/{id}/jobs/{jobId}/status, search."}),
            Map.entry("AuditAndIsolationApiSpec", new String[] {"Audit log and company isolation API",
                    "GET /api/audit-logs, and that one company can never reach another company's data."}),
            Map.entry("MigrationChecksumTest", new String[] {"Database migrations",
                    "The migrations in the application are exactly the ones Flyway recorded."}));

    /** Words that read better in capitals in a sentence made from a method name. */
    private static final Map<String, String> WORDS = Map.ofEntries(
            Map.entry("hr", "HR"), Map.entry("csrf", "CSRF"), Map.entry("json", "JSON"), Map.entry("xxe", "XXE"),
            Map.entry("id", "ID"), Map.entry("uuid", "UUID"), Map.entry("aaa", "AAA"), Map.entry("sql", "SQL"),
            Map.entry("401", "401"), Map.entry("400", "400"), Map.entry("403", "403"), Map.entry("404", "404"),
            Map.entry("409", "409"));

    /** One row; {@code label} is shown as is when set, {@code weight} is how many tests the row stands for. */
    private record Result(String method, String label, String status, long millis, Throwable error, int weight,
                          List<ApiCallLog.Call> calls) {
        String text() {
            return label != null ? label : sentence(method);
        }
    }

    private final Map<String, Long> started = new ConcurrentHashMap<>();
    private final Map<String, List<Result>> byClass = new LinkedHashMap<>();
    /** HTTP calls made while preparing a class (@BeforeAll), shown above its tests. */
    private final Map<String, List<ApiCallLog.Call>> setupCalls = new LinkedHashMap<>();
    private TestPlan plan;
    private long runStart;
    private ZonedDateTime runStartedAt;

    @Override
    public void testPlanExecutionStarted(TestPlan testPlan) {
        plan = testPlan;
        runStart = System.nanoTime();
        runStartedAt = ZonedDateTime.now();
    }

    @Override
    public void executionStarted(TestIdentifier id) {
        started.put(id.getUniqueId(), System.nanoTime());
        if (id.isTest()) {
            List<ApiCallLog.Call> before = ApiCallLog.drain();
            if (!before.isEmpty()) {
                synchronized (this) {
                    setupCalls.computeIfAbsent(className(id), k -> new ArrayList<>()).addAll(before);
                }
            }
        } else if (id.getSource().filter(ClassSource.class::isInstance).isPresent()) {
            ApiCallLog.drain();
        }
    }

    @Override
    public void executionSkipped(TestIdentifier id, String reason) {
        if (id.isTest()) {
            record(id, "SKIPPED", 0, null, null, 1);
        }
    }

    @Override
    public void executionFinished(TestIdentifier id, TestExecutionResult result) {
        long millis = Optional.ofNullable(started.get(id.getUniqueId()))
                .map(t -> (System.nanoTime() - t) / 1_000_000).orElse(0L);
        String status = result.getStatus() == TestExecutionResult.Status.SUCCESSFUL ? "PASSED" : "FAILED";
        if (id.isTest()) {
            record(id, status, millis, result.getThrowable().orElse(null), null, 1);
        } else if (status.equals("FAILED") && id.getSource().filter(ClassSource.class::isInstance).isPresent()) {
            // the whole class failed before its tests could run (e.g. setup error): all its tests count as failed
            int notRun = (int) Math.max(1, plan.getDescendants(id).stream().filter(TestIdentifier::isTest).count());
            record(id, status, millis, result.getThrowable().orElse(null),
                    "Could not start, so none of its " + notRun + " tests ran", notRun);
        }
    }

    private synchronized void record(TestIdentifier id, String status, long millis, Throwable error, String label, int weight) {
        String className = className(id);
        String method = id.getSource().filter(MethodSource.class::isInstance)
                .map(s -> ((MethodSource) s).getMethodName()).orElse("");
        byClass.computeIfAbsent(className, k -> new ArrayList<>())
                .add(new Result(method, label, status, millis, error, weight, ApiCallLog.drain()));
    }

    private String className(TestIdentifier id) {
        for (TestIdentifier cur = id; cur != null; cur = plan.getParent(cur).orElse(null)) {
            Optional<String> name = cur.getSource().flatMap(s -> s instanceof ClassSource c ? Optional.of(c.getClassName())
                    : s instanceof MethodSource m ? Optional.of(m.getClassName()) : Optional.empty());
            if (name.isPresent()) {
                return name.get().substring(name.get().lastIndexOf('.') + 1);
            }
        }
        return id.getDisplayName();
    }

    @Override
    public synchronized void testPlanExecutionFinished(TestPlan testPlan) {
        String target = System.getProperty(PROPERTY);
        if (target == null || target.isBlank() || byClass.isEmpty()) {
            return;
        }
        Duration took = Duration.ofNanos(System.nanoTime() - runStart);
        try {
            Path file = Path.of(target).toAbsolutePath();
            Files.createDirectories(file.getParent());
            Files.writeString(file, html(took), StandardCharsets.UTF_8);
            printSummary(took, file);
        } catch (IOException e) {
            System.err.println("Could not write the test report " + target + ": " + e.getMessage());
        }
    }

    // ---- console ---------------------------------------------------------------------------

    private void printSummary(Duration took, Path file) {
        int[] all = new int[3];
        System.out.println();
        System.out.println(title());
        for (Map.Entry<String, List<Result>> e : sorted()) {
            int[] c = count(e.getValue());
            for (int i = 0; i < 3; i++) {
                all[i] += c[i];
            }
            System.out.printf("  %s %-56s %3d/%d passed%n", c[1] == 0 ? "✔" : "✘",
                    title(e.getKey()) + " (" + kind(e.getKey()) + ")", c[0], c[0] + c[1] + c[2]);
            for (Result r : e.getValue()) {
                if (r.status().equals("FAILED")) {
                    System.out.println("      ✘ " + r.text() + ": " + firstLine(r.error()));
                }
            }
        }
        System.out.printf("%n  %d tests: %d passed, %d failed, %d skipped in %.1f s%n",
                all[0] + all[1] + all[2], all[0], all[1], all[2], took.toMillis() / 1000.0);
        System.out.println("  Report (open in a browser): " + file.toUri());
    }

    // ---- HTML ------------------------------------------------------------------------------

    private String html(Duration took) {
        int[] all = new int[3];
        sorted().forEach(e -> {
            int[] c = count(e.getValue());
            for (int i = 0; i < 3; i++) {
                all[i] += c[i];
            }
        });
        int total = all[0] + all[1] + all[2];
        boolean ok = all[1] == 0;
        StringBuilder h = new StringBuilder(32_000);
        h.append("""
                <!DOCTYPE html><html lang="en"><head><meta charset="utf-8">
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <title>%TITLE%</title><style>
                body{font:15px/1.5 system-ui,-apple-system,"Segoe UI",Roboto,sans-serif;color:#1f2933;margin:0;background:#f5f7fa}
                main{max-width:980px;margin:0 auto;padding:32px 24px 64px}
                h1{font-size:26px;margin:0 0 4px} h2{font-size:18px;margin:0}
                .muted{color:#616e7c} .small{font-size:13px}
                .banner{border-radius:10px;padding:18px 22px;margin:20px 0;color:#fff;display:flex;justify-content:space-between;align-items:center}
                .banner.ok{background:#1f7a4d} .banner.bad{background:#b42318}
                .banner b{font-size:22px}
                .tiles{display:flex;gap:12px;margin:0 0 24px}
                .tile{flex:1;background:#fff;border-radius:10px;padding:12px 16px;box-shadow:0 1px 2px rgba(0,0,0,.06)}
                .tile .n{font-size:24px;font-weight:600}
                .suite{background:#fff;border-radius:10px;margin:0 0 16px;box-shadow:0 1px 2px rgba(0,0,0,.06);overflow:hidden}
                .suite header{padding:14px 18px;border-bottom:1px solid #e4e7eb;display:flex;justify-content:space-between;gap:16px}
                .tag{display:inline-block;font-size:12px;border-radius:999px;padding:1px 8px;background:#e4e7eb;color:#3e4c59;margin-left:6px;vertical-align:2px}
                table{width:100%;border-collapse:collapse} td{padding:7px 18px;border-top:1px solid #f0f2f4;vertical-align:top}
                td.st{width:92px;white-space:nowrap} td.ms{width:70px;text-align:right;color:#616e7c;font-size:13px}
                .PASSED{color:#1f7a4d;font-weight:600} .FAILED{color:#b42318;font-weight:600} .SKIPPED{color:#8a6d00;font-weight:600}
                .err{color:#b42318;font-size:13px;margin-top:4px} pre{white-space:pre-wrap;font-size:12px;background:#f5f7fa;padding:8px;border-radius:6px}
                code{font-size:12px;color:#616e7c}
                details.calls{margin-top:4px} details.call{margin:4px 0 4px 14px} details.call summary{cursor:pointer;font-size:13px}
                .m{display:inline-block;min-width:52px;font:600 12px ui-monospace,monospace;color:#3e4c59}
                .s2{color:#1f7a4d;font-weight:600} .s4{color:#8a6d00;font-weight:600} .s5{color:#b42318;font-weight:600}
                .setup{padding:8px 18px;border-bottom:1px solid #f0f2f4}
                @media print{body{background:#fff}.suite,.tile{box-shadow:none;border:1px solid #e4e7eb}.suite{break-inside:avoid}}
                </style></head><body><main>
                """);
        h.append("<h1>").append(esc(title())).append("</h1>");
        h.append("<div class=\"muted\">").append(esc(runStartedAt.format(DateTimeFormatter.ofPattern("d MMMM yyyy, HH:mm:ss z", Locale.ENGLISH))))
                .append(" · Java ").append(esc(System.getProperty("java.version")))
                .append(" · ").append(esc(System.getProperty("os.name"))).append(' ').append(esc(System.getProperty("os.arch")));
        if (byClass.keySet().stream().anyMatch(c -> c.endsWith("IT") || c.endsWith("ApiSpec"))) {
            h.append(" · application ").append(esc(System.getProperty("it.base.url", "https://localhost:8443")));
        }
        h.append("</div>");
        h.append("<div class=\"banner ").append(ok ? "ok" : "bad").append("\"><b>")
                .append(ok ? "All " + all[0] + " tests passed" : all[1] + " of " + total + " tests failed")
                .append("</b><span>").append(String.format(Locale.ROOT, "%.1f s", took.toMillis() / 1000.0)).append("</span></div>");
        h.append("<div class=\"tiles\">")
                .append(tile(total, "tests")).append(tile(all[0], "passed")).append(tile(all[1], "failed")).append(tile(all[2], "skipped"))
                .append("</div>");

        for (Map.Entry<String, List<Result>> e : sorted()) {
            int[] c = count(e.getValue());
            h.append("<section class=\"suite\"><header><div><h2>").append(c[1] == 0 ? "✔ " : "✘ ").append(esc(title(e.getKey())))
                    .append("<span class=\"tag\">").append(kind(e.getKey())).append("</span></h2><div class=\"muted small\">")
                    .append(esc(about(e.getKey()))).append(" <code>").append(esc(e.getKey())).append("</code></div></div>")
                    .append("<div class=\"").append(c[1] == 0 ? "PASSED" : "FAILED").append("\">").append(c[0]).append('/')
                    .append(c[0] + c[1] + c[2]).append("</div></header>");
            List<ApiCallLog.Call> setup = setupCalls.getOrDefault(e.getKey(), List.of());
            if (!setup.isEmpty()) {
                h.append("<div class=\"setup\">").append(calls(setup, "Setup before these tests: " + setup.size() + " API calls")).append("</div>");
            }
            h.append("<table>");
            for (Result r : e.getValue()) {
                h.append("<tr><td class=\"st ").append(r.status()).append("\">")
                        .append(switch (r.status()) { case "PASSED" -> "✔ Passed"; case "FAILED" -> "✘ Failed"; default -> "– Skipped"; })
                        .append("</td><td>").append(esc(r.text()));
                if (r.error() != null) {
                    h.append("<div class=\"err\">").append(esc(firstLine(r.error()))).append("</div><details><summary class=\"small\">Details</summary><pre>")
                            .append(esc(stack(r.error()))).append("</pre></details>");
                }
                h.append(calls(r.calls(), r.calls().size() == 1 ? "1 API call" : r.calls().size() + " API calls"));
                h.append("</td><td class=\"ms\">").append(r.millis()).append(" ms</td></tr>");
            }
            h.append("</table></section>");
        }
        h.append("<p class=\"muted small\">Integration tests call the running application over HTTPS and create companies named test_…; "
                + "automated_testcase/cleanup-test-data.sh removes them. Test sources: automated_testcase/src/.</p>");
        h.append("</main></body></html>\n");
        return h.toString().replace("%TITLE%", esc(title()));
    }

    /** The HTTP calls of one test: method, path, status and time, with request and response bodies on click. */
    private static String calls(List<ApiCallLog.Call> calls, String summary) {
        if (calls == null || calls.isEmpty()) {
            return "";
        }
        StringBuilder h = new StringBuilder("<details class=\"calls\"><summary class=\"small\">").append(esc(summary)).append("</summary>");
        for (ApiCallLog.Call c : calls) {
            String cls = c.status() < 300 ? "s2" : c.status() < 500 ? "s4" : "s5";
            h.append("<details class=\"call\"><summary><span class=\"m\">").append(esc(c.method())).append("</span> <code>")
                    .append(esc(c.path())).append("</code> → <span class=\"").append(cls).append("\">").append(c.status())
                    .append("</span> <span class=\"muted small\">").append(c.millis()).append(" ms</span></summary>");
            if (!c.requestBody().isEmpty()) {
                h.append("<div class=\"small muted\">Request body</div><pre>").append(esc(c.requestBody())).append("</pre>");
            }
            h.append("<div class=\"small muted\">Response body</div><pre>")
                    .append(esc(c.responseBody().isEmpty() ? "(empty)" : c.responseBody())).append("</pre></details>");
        }
        return h.append("</details>").toString();
    }

    private static String tile(int n, String label) {
        return "<div class=\"tile\"><div class=\"n\">" + n + "</div><div class=\"muted small\">" + label + "</div></div>";
    }

    // ---- helpers ---------------------------------------------------------------------------

    /** Integration classes first (they show the application working), then unit, each by title. */
    private List<Map.Entry<String, List<Result>>> sorted() {
        List<Map.Entry<String, List<Result>>> list = new ArrayList<>(byClass.entrySet());
        list.sort((a, b) -> {
            int kind = Integer.compare(rank(a.getKey()), rank(b.getKey()));
            return kind != 0 ? kind : title(a.getKey()).compareTo(title(b.getKey()));
        });
        return list;
    }

    private static int rank(String cls) {
        return cls.endsWith("ApiSpec") ? 0 : cls.endsWith("IT") ? 1 : 2;
    }

    private static int[] count(List<Result> results) {
        int[] c = new int[3];
        for (Result r : results) {
            c[switch (r.status()) { case "PASSED" -> 0; case "FAILED" -> 1; default -> 2; }] += r.weight();
        }
        return c;
    }

    private static String title(String cls) {
        return ABOUT.containsKey(cls) ? ABOUT.get(cls)[0] : cls;
    }

    private static String about(String cls) {
        return ABOUT.containsKey(cls) ? ABOUT.get(cls)[1] : "";
    }

    private static String kind(String cls) {
        return cls.endsWith("IT") ? "integration" : cls.endsWith("ApiSpec") ? "API" : "unit";
    }

    private static String title() {
        return System.getProperty("candidatelite.report.title", "CandidateLite automated test report");
    }

    /** accountLocksAfterFiveFailedAttempts -> "Account locks after five failed attempts". */
    static String sentence(String method) {
        String[] words = method.replaceAll("([a-z0-9])([A-Z])", "$1 $2").replaceAll("([A-Z])([A-Z][a-z])", "$1 $2").replaceAll("([a-zA-Z])([0-9])", "$1 $2")
                .toLowerCase(Locale.ROOT).split(" ");
        StringBuilder s = new StringBuilder();
        for (String w : words) {
            if (!s.isEmpty()) {
                s.append(' ');
            }
            s.append(WORDS.getOrDefault(w, w));
        }
        return s.isEmpty() ? method : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static String firstLine(Throwable t) {
        if (t == null) {
            return "";
        }
        String msg = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
        // REST Assured starts with "1 expectation failed."; the useful part is what follows
        String useful = msg.lines().map(String::strip).filter(l -> !l.isEmpty() && !l.matches("\\d+ expectations? failed\\."))
                .limit(3).reduce((a, b) -> a + " " + b).orElse(msg);
        return useful;
    }

    private static String stack(Throwable t) {
        StringWriter w = new StringWriter();
        t.printStackTrace(new PrintWriter(w));
        return w.toString().lines().limit(25).reduce((a, b) -> a + "\n" + b).orElse("");
    }

    private static String esc(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
