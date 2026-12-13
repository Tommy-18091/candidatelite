# CandidateLite

Candidate management as a multi-tenant SaaS: Jakarta Servlet on Tomcat, Apache Camel (XML DSL)
routing, Hibernate multi-tenancy with **one PostgreSQL schema per organization** (AAA tables in
`public`, each organization's data in schema `db<organization id>`, all in database `candidatelite`), and an Ember.js UI.

> Status: AAA (HR sign-up, login, logout, session, tenant resolution, RBAC, audit, temporary
> passwords) and the recruitment core (teams, jobs, candidates, applications, search) are done,
> with the Ember UI for HR and recruiters. Rate limiting, the dashboard and the full docs follow.
> How Hibernate and Ember are wired, with a debugging guide:
> [documentation/hibernate-ember-guide.md](documentation/hibernate-ember-guide.md).
> Decisions and their reasons: [documentation/decisions-log.md](documentation/decisions-log.md).

## Layout

```
candidatelite/
├── jdk17/                      bundled JDK 17 (not in Git)
├── apache-tomcat-10.1.63/      bundled Tomcat 10.1 (not in Git)
└── development-files/          ← this repository
    ├── backend/                Maven WAR (Java 17, Jakarta Servlet 6)
    ├── frontend/               Ember.js app (Vite), bundled into the WAR at build time
    ├── database/               readable schema copies
    ├── deployment/             env.sh; tomcat/ = files copied into Tomcat (bin/, conf/, scripts/)
    ├── scripts/                deploy.sh, package-tomcat.sh, tomcat.sh, reset-database.sh, cleanup-test-tenants.sh
    └── documentation/
```

## Run it

Prerequisites: PostgreSQL 14+ running locally, Node 22 (`nvm install 22`), the bundled JDK and Tomcat next to this folder.

1. **Database and configuration** (once): creates role `candidatelite_app`, the empty `candidatelite`
   database and `../apache-tomcat-10.1.63/conf/candidatelite.properties` with a generated password:
   ```bash
   source deployment/env.sh && deployment/tomcat/scripts/setup-database.sh
   ```
2. **Build and deploy** (builds the UI and the WAR, deploys as ROOT, starts Tomcat):
   ```bash
   scripts/deploy.sh
   ```
   Open <https://localhost:8443> (http://localhost:8080 redirects there). Tables are created by Flyway on startup; each sign-up creates a new `db<organization id>` schema.

Other commands: `scripts/tomcat.sh start|stop|restart|status|log`, `scripts/reset-database.sh` (drops and recreates the `candidatelite` database, asks first),
`../apache-tomcat-10.1.63/scripts/seed-demo-data.sh` (loads demo data; prints the logins).

### HTTPS

Tomcat serves only HTTPS: `https://localhost:8443`, TLS 1.2/1.3, HTTP/2 (`deployment/tomcat/conf/server.xml`).
The key and self-signed certificate are `conf/ssl/candidatelite.key` (RSA 3072, mode 600) and
`conf/ssl/candidatelite.crt` (localhost / 127.0.0.1 / ::1). The zip ships a pair made for it (825 days), so the machine
that runs it needs no `openssl`; `bin/tomcat.sh start` creates one with `openssl` (365 days) only when they are missing,
and `scripts/create-certificate.sh --force` renews them. The browser warns once because the certificate is self-signed.
The scripts, the seed program and the integration tests trust exactly that certificate.

### One command for the interviewer

`deployment/tomcat/quickstart.sh` ships at the top of the Tomcat folder: `sh quickstart.sh` checks the requirements,
runs `setup-database.sh` unless the configured database already answers, starts Tomcat, and loads the demo data;
`--with-tests` then runs the automated tests and removes their test companies. Every step is safe to repeat.

### Automated tests inside Tomcat

`deploy.sh` also fills Tomcat's `automated_testcase/` (via `scripts/build-test-bundle.sh`): compiled tests, JUnit runner,
Mockito and test sources. `automated_testcase/run-tests.sh [unit|integration|all]` runs them on the bundled Java,
without Maven; `automated_testcase/cleanup-test-data.sh` removes the `test_*` companies afterwards. Each run writes an HTML report
(`report/test-report.html`). `run-tests.sh api` runs the REST Assured API suite (`src/test/java/.../api`, 45 tests,
all 21 operations) and writes `report/api-test-report.html` with every HTTP call. Run it a minute after the JUnit tests,
because of the rate limit.
Developers can still use `./mvnw test` and `./mvnw verify -Pit` in `backend/`.

### Logs

`logs/application.log` in Tomcat is the application log (daily files `application.YYYY-MM-DD.log`, 30 days),
configured in `deployment/tomcat/conf/candidatelite-logback.xml`, which Tomcat reads every 30 seconds.
Each line has the request id, user, company and IP. INFO covers every request and operation, WARN every security
event (failed or blocked logins, expired session cookie, CSRF, access denied, probing, Tomcat rate limit 429).
Set `com.candidatelite` to `DEBUG` there for more detail; `bin/tomcat.sh log` follows the file.
Startup failures and Tomcat's own messages stay in `logs/catalina.out`.

### Hand it out as a Tomcat zip

`deploy.sh` also copies `deployment/tomcat/` into Tomcat, so the deployed Tomcat runs on its own:
`bin/tomcat.sh`, `scripts/setup-database.sh`, `scripts/reset-database.sh`, `scripts/seed-demo-data.sh`.
It runs on the Java 17 runtimes bundled in Tomcat's `jre/` (Linux x64, macOS arm64 and x64; `bin/java-home.sh` picks one),
so the zip needs only PostgreSQL. `scripts/fetch-java-runtimes.sh` downloads them once (checksums pinned).
`scripts/package-tomcat.sh` zips it to `../candidatelite-tomcat.zip` together with
`documentation/CandidateLite-Run-Guide.pdf` and `documentation/CandidateLite-Data-Model.pdf`, leaving out `conf/candidatelite.properties` (your password), your own `conf/ssl` (it bundles a newly made demo certificate instead), logs and temp files.
Do not zip the Tomcat folder by hand: it would include your password.

UI development with hot reload (proxies `/api` to Tomcat on https://localhost:8443):
```bash
cd frontend && npm start        # http://localhost:4200
```

## Tests

```bash
cd backend
./mvnw test             # unit tests (no database needed)
./mvnw verify -Pit      # + HTTP integration tests against the running app on https://localhost:8443
```
Integration tests create organizations named `test_*`. Remove them with `scripts/cleanup-test-tenants.sh` (asks first).

## API (Slice 1)

| Method | Path | Access |
|---|---|---|
| GET | `/api/health` | public |
| POST | `/api/auth/signup` (HR sign-up: creates the company) | public |
| POST | `/api/auth/login` (`{"email","password"}`) | public |
| GET | `/api/auth/me` | session |
| POST | `/api/auth/logout` | session + CSRF |
| POST | `/api/auth/change-password` (`{"currentPassword","newPassword"}`) | session + CSRF |
| GET/POST | `/api/org/members` (POST = add recruiter with temporary password and teams) | tenant, HR |
| PUT | `/api/org/members/{userId}/teams` | tenant, HR |
| GET | `/api/teams` | tenant, HR + recruiter (recruiter: own teams) |
| POST | `/api/teams` | tenant, HR |
| GET | `/api/jobs?teamId=&status=` | tenant, HR + recruiter (recruiter: own teams) |
| POST | `/api/jobs` | tenant, HR |
| PUT | `/api/jobs/{id}/status` | tenant, HR |
| GET | `/api/candidates?name=&email=&phone=&location=&company=&skill=&minExp=&maxExp=&teamId=&jobId=&status=&page=&size=` | tenant, HR + recruiter (recruiter: own teams) |
| POST | `/api/candidates` | tenant, HR + recruiter |
| GET/PUT | `/api/candidates/{id}` | tenant, HR + recruiter (recruiter: own teams) |
| DELETE | `/api/candidates/{id}` | tenant, HR |
| PUT | `/api/candidates/{id}/jobs/{jobId}/status` | tenant, HR |
| GET | `/api/audit-logs?page=&size=` | tenant, HR |

HR = role `ADMIN`, recruiter = role `RECRUITER`. A recruiter created with a temporary password gets 403 `PASSWORD_CHANGE_REQUIRED` on every tenant endpoint until they change it.

Responses: `{"data": ...}` on success, `{"error": {"code","message","fields","requestId"}}` on failure.
State-changing requests need the `X-CSRF-Token` header (token returned by login, sign-up and `/me`).