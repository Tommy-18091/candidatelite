# CandidateLite automated tests

Two suites, both running on the Java runtime bundled in this Tomcat (`jre/`), so you don't need
Maven or a JDK:

- **JUnit tests:** 78 tests, 40 unit and 38 integration. Report: `report/test-report.html`.
- **API test suite (REST Assured):** 45 tests covering all 21 API operations, with valid input
  and the errors and attacks each must refuse. Report: `report/api-test-report.html`, which also
  shows every HTTP call each test made.

## How to run

Run these from the `apache-tomcat-10.1.63` folder, after the application is set up (run guide steps 1–3):

```sh
bin/tomcat.sh start                          # integration tests need the running application
automated_testcase/run-tests.sh              # the 78 JUnit tests (about 20 seconds)
automated_testcase/run-tests.sh api          # the 45 API tests (about 20 seconds)
automated_testcase/run-tests.sh unit         # only the 40 unit tests (no running application needed)
automated_testcase/run-tests.sh integration  # only the 38 integration tests
automated_testcase/cleanup-test-data.sh      # afterwards: remove the test companies (asks first)
```

The screen shows one line per test group, with ✔ or ✘ and any failure reason, then the totals:
`78 tests: 78 passed, 0 failed, 0 skipped`. The exit code is 0 only if every test passed.

**Report:** `automated_testcase/report/test-report.html`. Open it in a browser. It shows a green
or red banner, the totals, and every test as a readable sentence (e.g. "Account locks after five
failed attempts — ✔ Passed") with its duration, grouped by what the group proves. A failed test
shows the reason, with full details one click away. It prints cleanly, so you can save it as PDF
from the browser. Each run replaces it.

**API report:** `automated_testcase/report/api-test-report.html` looks the same, and under every
test it lists the HTTP calls it made: method, path, status code and time. Click a call to see the
request and response bodies. Passwords and CSRF tokens are masked as `***`.

**Run the two suites a minute apart.** Tomcat's rate limiter allows about 300 API calls per
minute from one IP address (`web.xml`), and the two suites together make more than that. If you
run them back to back, the second gets `429 Too Many Requests`. That is the protection working,
and it is logged in `logs/application.log`. `sh quickstart.sh --with-tests` waits for you.

The line `[Fatal Error] :2:10: DOCTYPE is disallowed ...` is expected. `SecurityPolicyLoaderTest`
sends a security policy with a DOCTYPE on purpose, to prove that XML external entities (XXE) are
refused, and the XML parser prints this line when it refuses it.

## What the integration tests do

They act like a real client. They call `https://localhost:8443` over HTTPS and trust only
`conf/ssl/candidatelite.crt`. `TenantSchemaRoutingIT` also connects to PostgreSQL with the settings
in `conf/candidatelite.properties`.

Every run signs up new companies named `test_…` with random suffixes, so the tests never touch
existing data and can run again at any time. `cleanup-test-data.sh` deletes only companies
named `test_*`, their schemas and their users, and then restarts the application.

They run from one IP address. That stays well below Tomcat's rate limit
(300 API requests a minute per IP address).

## What is covered

| Test class | Kind | What it proves |
|---|---|---|
| `AuthApiSpec` | API | Sign-up, login (new session id), the same 401 for unknown email and wrong password, lockout after 5 failures, logout, forged cookie, CSRF, malformed JSON, change password |
| `TeamsAndJobsApiSpec` | API | Teams and jobs: create, unique names, validation, recruiter sees only their teams' jobs, open/close a job, recruiters may not create |
| `RecruitersApiSpec` | API | Add a recruiter (temporary password), validation, duplicate email 409, forced password change, move between teams, recruiters may not manage members |
| `CandidatesApiSpec` | API | Create (with at least one job), read, update, delete (HR only), validation, duplicate email, application stages (HR only), search filters, team visibility, closed jobs |
| `AuditAndIsolationApiSpec` | API | The audit trail (HR only), and that another company can't read a candidate or use a team |
| `HealthAndRoutingApiSpec` | API | Health check, unknown endpoint 404, wrong method 405, no login 401 |
| `AuthFlowIT` | integration | Sign-up (user, company, schema, audit row); login with session-id regeneration; logout; same 401 for unknown user and wrong password; lockout after 5 failures; forged or expired session cookie rejected; CSRF token required; 400 for bad JSON, unknown fields and invalid input; 409 for duplicates; 404 for unknown paths |
| `RecruitmentIT` | integration | Teams, jobs, recruiters and candidates end to end: only HR creates teams and jobs; recruiters see only their own teams' jobs and candidates; a recruiter must change the temporary password; candidate create/read/update/delete with job applications; only HR changes an application status; closed jobs; search; duplicate email (case-insensitive) |
| `TenantAccessIT` | integration | Each company has its own schema; the company comes from the session, never from the client; recruiters cannot call HR endpoints; the audit log shows only the user's own company |
| `TenantSchemaRoutingIT` | integration (database) | A session sees only its company's schema, never the shared login tables; unknown companies are rejected; pooled connections don't leak a schema to the next company |
| `SecurityPolicyLoaderTest`, `PathPatternTest`, `RouteSecurityConsistencyTest` | unit | `security.xml` is parsed safely (no XXE); deny by default; every API route has exactly one security rule |
| `InputValidatorTest`, `CandidateQueryTest` | unit | Input validation and normalisation; search uses bind parameters only (no SQL injection) |
| `PasswordHasherTest`, `UserLockoutTest` | unit | BCrypt hashes are salted; overlong passwords are refused; lockout and unlock timing |
| `TenantConnectionProviderTest`, `TenantNamesTest` | unit | Connections are switched to the right schema and reset afterwards; schema names are always `db<company id>` |
| `ControllerFactoryTest` | unit | Operations resolve to controllers; unknown operation is 404 |
| `MigrationChecksumTest` | unit | The database migrations shipped in the app match the checksums Flyway recorded |

The test source code is in `automated_testcase/src/`. The compiled tests are in
`lib/candidatelite-tests.jar`, together with the JUnit runner and Mockito. The application's own
classes and libraries are read from `webapps/ROOT`.
