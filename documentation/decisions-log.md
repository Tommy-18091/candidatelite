# Decisions Log – CandidateLite

A running record of engineering decisions, who made them, and why.
It is the source for `ai-usage.md` (where AI was used, what was accepted, changed or rejected).

**Status values:** `PROPOSED` (awaiting approval) · `APPROVED` · `REJECTED` · `SUPERSEDED`
**Origin values:** `SPEC` (from my research spec) · `AI` (proposed by the AI assistant) · `ME` (my own decision) · `AI→ME` (AI proposed, I changed it)

---

## 1. Context

| Item | Value |
|---|---|
| Assignment | Java application that manages, searches and filters candidates. Must include CRUD, validation and errors, persistence, automated tests, a design doc, an AI-usage doc, and a written scalability plan. |
| My research spec | `candidate_management_saas_application_specification.md`: a multi-tenant SaaS design with one database per tenant |
| Deadline | 2 days |
| Started | 2026-12-11 |

### Environment as found (2026-12-11)

| Tool | Found | Action |
|---|---|---|
| JDK | Zulu 17.0.21 in `candidatelite/jdk17/`. System `java` is 17.0.8. | Always set `JAVA_HOME` to the bundled JDK. |
| Tomcat | 10.1.63 in `candidatelite/apache-tomcat-10.1.63/`. Windows build, but includes the `.sh` scripts. | Use as is, make the `.sh` scripts executable. Servlet 6, so `jakarta.*` packages only. |
| PostgreSQL | 14.24, cluster `14/main`, `127.0.0.1:5432` | Use as is. Do not upgrade it. |
| Node / npm | 18.17.1 / 9.6.7 (system) | Too old: ember-cli 7.4 needs Node ≥ 22.22. Install Node 22 through nvm in my user account. |
| Maven | Not installed | Use the Maven Wrapper (`mvnw`). No system install. |
| Git | Installed | Initialise the repository in `development-files/`. |
| sudo | Needs a password | I run the PostgreSQL bootstrap script myself. |

---

## 2. Decisions

### Scope and process

| ID | Decision | Origin | Status |
|---|---|---|---|
| D-001 | **Keep the full spec, built in vertical slices.** Slice 1: AAA, tenant filter, candidate CRUD and search through Camel, plus HTTP tests. Slice 2: `security.xml`, RBAC, rate limiting, CSRF. Slice 3: Ember shell with Chart.js. Slice 4: docs and polish. *Why:* there is a working, tested core after Slice 1, so if time runs out the missing pieces are at the edges, not the middle. | AI→ME | APPROVED |
| D-002 | **Ownership split.** The AI designs the AAA module (control plane). I design the candidate module (tenant schema, entity, search and filter). | ME | SUPERSEDED: on 2026-12-12 I asked the AI to build the recruitment core too (D-100 to D-114) |
| D-003 | **Keep this log while building.** Every rejected AI suggestion is recorded in section 4. | AI | APPROVED |

### Repository and layout

| ID | Decision | Origin | Status |
|---|---|---|---|
| D-010 | **`development-files/` is the Git repository** (source code, build files, scripts, docs). The JDK and Tomcat stay outside Git. *Why:* about 220 MB of binaries does not belong in version control. | AI | APPROVED |
| D-011 | **The spec's `bundled/jdk` and `bundled/tomcat` become config**: `deployment/env.sh` points at `../jdk17` and `../apache-tomcat-10.1.63`. `setup.md` explains how to get them. | AI | APPROVED |
| D-012 | **Do not edit Tomcat's files by hand.** `setenv.sh`, `context.xml` and the app properties live in `deployment/` and are copied in by `scripts/deploy.sh`. | AI | APPROVED |
| D-013 | **Maven Wrapper** (`mvnw`) instead of installing Maven on the system. | AI | APPROVED |

### Platform and libraries

Versions are checked against Maven Central and npm at the start of each slice.

| ID | Decision | Origin | Status |
|---|---|---|---|
| D-020 | **Hibernate ORM 6.6.x** (Jakarta Persistence 3.1). *Why:* the spec's multi-tenancy APIs match 6.x. Hibernate 7 renamed parts of them. | AI | APPROVED |
| D-021 | **Two SessionFactories.** One single-database factory for the control plane, and one multi-tenant factory (`MultiTenantConnectionProvider` plus `CurrentTenantIdentifierResolver`) for the `candidate_org_*` databases. | AI | SUPERSEDED by D-090 |
| D-022 | **Apache Camel 4.x without Spring.** A `ServletContextListener` starts a `DefaultCamelContext` and loads `camel-routes.xml` with Camel's XML DSL (`<routes>` / `<rest>`, not the Spring `<camelContext>` format). `CamelHttpTransportServlet` is registered in `web.xml` on `/api/*`, so the filters on `/api/*` always run first. Use the newest LTS line. | AI | APPROVED |
| D-023 | **Flyway** applies the control-plane schema and `tenant-schema.sql` to every tenant database, so schema changes reach all tenants. | AI | APPROVED |
| D-024 | **BCrypt, cost 12** (`at.favre.lib:bcrypt`, pure Java). Passwords limited to 8–72 bytes (BCrypt's 72-byte input limit). | AI | APPROVED |
| D-025 | **HikariCP: one small pool per tenant** (max 5, min idle 0). Pools are created at startup and when a tenant is provisioned, never per request. | SPEC + AI | SUPERSEDED by D-091 |
| D-026 | **Logging:** SLF4J with Logback. The MDC carries `requestId`, `userId` and `tenantId`. Passwords, hashes, tokens and candidate personal data are never logged. | AI | APPROVED |
| D-027 | **Bucket4j** for rate limiting, in memory, one instance. | SPEC | APPROVED |
| D-028 | **ESAPI used narrowly** (Validator and Encoder, `jakarta` classifier). *Why:* the API returns JSON and Ember escapes output by default, so ESAPI's other features add configuration without benefit. | AI | APPROVED |
| D-029 | **Same origin in production:** the built Ember files are served from inside the WAR. CORS is used only in development, through the ember-cli proxy. | AI | APPROVED |
| D-030 | **Node 22 LTS through nvm, ember-cli 7.x, Chart.js 4.x.** | AI | APPROVED |

### AAA behaviour

| ID | Decision | Origin | Status |
|---|---|---|---|
| D-040 | **Sign-up always creates a new organization**, and the new user becomes its `ADMIN`. Nobody can join an existing organization through sign-up. *Why:* the spec's "organization selection" option would let anyone join any organization. | AI | APPROVED |
| D-041 | **Admins add members** with `POST /api/org/members`: username, email, temporary password and role. If an account with that email already exists, it gets an added membership, so one user can belong to several organizations, which exercises `select-tenant`. The `INVITED` status is reserved for a later invite-by-email flow. | AI | SUPERSEDED by D-103 (one email = one account) and D-115 |
| D-042 | **Provisioning is a state machine, not one transaction.** (1) Insert the organization and registry row as `PROVISIONING`. (2) `CREATE DATABASE`, outside any transaction. (3) Run the tenant migrations with Flyway. (4) Register the Hikari pool. (5) Mark it `ACTIVE`. On failure, mark it `FAILED`, undo what was done, and return 500. *Why:* `CREATE DATABASE` cannot run inside a transaction. | AI | SUPERSEDED by D-092 |
| D-043 | **The server generates tenant database names:** `candidate_org_` plus a slug taken from the organization name. The name must match `^candidate_org_[a-z0-9_]{1,49}$`, stays within PostgreSQL's 63-byte limit, and gets a numeric suffix if it is already taken. *Why:* identifiers cannot be bound as parameters in `CREATE DATABASE`, so a strict pattern prevents SQL injection. | AI | SUPERSEDED by D-092 |
| D-044 | **Login responses do not reveal why login failed.** Unknown user, wrong password, locked and inactive accounts all get the same `401 Invalid credentials`. For unknown users the server still checks the password against a dummy BCrypt hash so the response takes the same time. The real reason goes into `audit_logs.details`. | AI | APPROVED |
| D-045 | **Temporary lockout:** 5 failed attempts in a row set `locked_until = now() + 15 min`, and a successful login resets the counter. The `LOCKED` status means a manual or admin lock, which does not expire. | AI | APPROVED |
| D-046 | **Choosing the active tenant at login:** if the user has exactly one `ACTIVE` membership, login sets `ACTIVE_TENANT_ID` automatically. If there are several, login returns the list and the frontend calls `POST /api/auth/select-tenant`. If there are none, login returns `403`. | AI | SUPERSEDED by D-115 (login always sets the one company) |
| D-047 | **The tenant filter re-reads the membership from the control plane on every request.** *Why:* a suspended membership or a role change takes effect on the next request. *Cost:* one indexed primary-key lookup per request. A short cache is the scaling option. | SPEC + AI | APPROVED |
| D-048 | **Session attributes:** `USER_ID`, `AUTHENTICATED`, `ACTIVE_TENANT_ID`, `CSRF_TOKEN`. The role is never stored in the session (see D-047). | SPEC + AI | APPROVED |
| D-049 | **Fixed roles, permissions in `security.xml`.** There are no `roles` or `permissions` tables. Roles are the fixed set `ADMIN`, `RECRUITER`, `VIEWER`, and `security.xml` maps each role to the URL patterns and methods it may call. *Why:* three fixed roles do not justify editable permission tables. Moving to tables is a scaling option. | AI | APPROVED; roles reduced to `ADMIN` and `RECRUITER` by D-115 |
| D-050 | **CSRF protection:** a per-session token, returned by `login` and `/me`, and sent as the `X-CSRF-Token` header on POST, PUT and DELETE. Cookies use `SameSite=Lax`, are `HttpOnly`, and are `Secure` when HTTPS is enabled. `login` and `signup` are protected by SameSite plus an IP rate limit. | AI | APPROVED |
| D-051 | **Rate-limit keys:** `USER` for authenticated endpoints and `IP` for `login` and `signup`, to slow down brute-force attempts. | AI | APPROVED |
| D-052 | **Audit writes happen after the commit and never block the request.** Candidate changes commit in the tenant database. The audit row is then written to the control plane. If that write fails, the error is logged at ERROR level and the request still succeeds. *Why:* there is no atomic transaction across two databases. The outbox pattern is the scaling option. | AI | APPROVED |
| D-053 | **The audit log is append-only.** A trigger rejects UPDATE and DELETE on `audit_logs`. | AI | APPROVED |
| D-054 | **The audit log never stores credentials.** For a failed login with an unknown user, `user_id` is NULL and the identifier the person typed is not stored. *Why:* people sometimes type their password into the username field. | AI | APPROVED |

### Slice 1 implementation decisions (2026-12-11)

| ID | Decision | Origin | Status |
|---|---|---|---|
| D-070 | **The Camel REST route id is the operation key** (for example `auth.login`). Every route goes to `direct:dispatch`, then `CentralDispatcher`, which looks up the key in the `ControllerFactory` registry. `inlineRoutes="false"` keeps each route id stable. | AI | APPROVED |
| D-071 | **The dispatcher clears all Camel message headers before writing the response.** *Why:* camel-servlet copies message headers to the HTTP response, so request headers (cookies, CSRF token) would otherwise be echoed back. An integration test checks this. | AI | APPROVED |
| D-072 | **Filters and Camel run on one thread.** camel-servlet runs synchronously and `direct:` does not switch threads, so the `ThreadLocal` tenant and request context set by the filters is visible in the dispatcher. If async processing is ever enabled, the context must be passed explicitly. | AI | APPROVED |
| D-073 | **The tenant SessionFactory starts with `hibernate.boot.allow_jdbc_metadata_access=false`.** *Why:* at boot there may be no tenant database, and there is deliberately no default one to inspect. | AI | APPROVED |
| D-074 | **Every tenant database has a `tenant_metadata` row** (tenant V1 migration). It is checked against the registry before the pool is registered, so a wrong registry row cannot route one tenant into another's database. | AI | SUPERSEDED by D-092 |
| D-075 | **Sign-up logs the user in immediately** (the spec allows either option): returns 201 with a session. | AI | APPROVED |
| D-076 | **Login checks the password outside any database transaction.** A short read, then BCrypt, then a short write with a row lock. *Why:* about 250 ms of BCrypt must not hold a pooled connection. | AI | APPROVED |
| D-077 | **`security.xml` endpoint rules come first, deny by default.** Each rule has `access` = `public` / `authenticated` / `tenant` plus optional `roles`. An `/api` path with no rule returns 404, and a wrong method returns 405. The authentication, CSRF, tenant and authorization filters all read the same matched rule. | AI | APPROVED |
| D-078 | **The app is deployed as Tomcat's ROOT app.** `deploy.sh` moves Tomcat's sample apps (ROOT, docs, examples, manager, host-manager) to `webapps.dist/`: reversible, and they are a known attack surface. | AI | APPROVED |
| D-079 | **The JDBC driver class is set explicitly** in HikariCP. Tomcat does not auto-register drivers packaged inside a web app, and JDBC drivers are deregistered on shutdown to prevent classloader leaks. | AI | APPROVED |
| D-080 | **Ember 7.4 (Vite, strict GJS templates) without ember-data.** One small `api` service wraps `fetch` (credentials, CSRF header, global 401 handling to `/login`). A `session` service mirrors `/api/auth/me`. The `authenticated` parent route re-validates the session on every transition, and again when the browser tab becomes visible. | AI | APPROVED |
| D-081 | **Organization names may contain `_`.** Found while running the integration tests: the first rule rejected it, and there is no reason to refuse it. | AI | APPROVED |
| D-082 | **Login failures for users with no tenant context have `tenant_id = NULL`**, so they do not appear in an organization's Audit view; they are only in the control plane. Open question for later: show them to the admins of the user's organizations? | AI | PROPOSED |

### Change: schema-per-tenant instead of database-per-tenant (2026-12-12)

After reviewing Slice 1 I chose to keep everything in **one database** (`candidatelite`): the AAA tables and the tenant registry in schema `public`, and **one schema per organization** (`org_<slug>`) instead of one database each. The database was reset; there was no data to migrate, so the V1 migrations were edited in place.

| ID | Decision | Origin | Status |
|---|---|---|---|
| D-090 | **One database, `candidatelite`.** Schema `public` holds the control plane (users, organizations, memberships, audit log, `tenant_schema_registry`). Each organization gets schema `org_<slug>`. There are still two SessionFactories: control plane (schema `public`), and multi-tenant with Hibernate `MultiTenantConnectionProvider` plus `CurrentTenantIdentifierResolver`, now switching schemas instead of databases. *Why:* simpler operations (one database to back up and monitor), cheap tenant creation, and the connection count no longer grows with the number of tenants. *Trade-off:* isolation is weaker than separate databases: the same database and role, separated by `search_path`. A per-tenant database role is the hardening option. | ME | APPROVED |
| D-091 | **Two fixed pools on the one database:** `control-plane` (search_path `public`, max 10) and `tenants` (shared by all tenants, max 10, idle search_path `pg_catalog`). They are separate so tenant traffic cannot starve logins. | AI | APPROVED |
| D-092 | **How a request reaches its schema.** `TenantConnectionProvider` borrows a connection from the tenant pool, calls `setSchema("org_<slug>")` (search_path = only that schema, without `public`) and **commits that change at once**. *Why:* with auto-commit off, a later rollback would otherwise silently revert the search_path. On release it rolls back, resets to the neutral schema and closes. Provisioning: `CREATE SCHEMA`, then Flyway migrates that schema (its own history table), then the `tenant_metadata` ownership check, then register. Schema names are server-generated and must match `^org_[a-z0-9_]{1,49}$`. | AI | APPROVED |
| D-093 | **Database role and bootstrap:** `candidatelite_app` owns `candidatelite` and its `public` schema. `CONNECT` and `CREATE ON SCHEMA public` are revoked from `PUBLIC`. Bootstrap: `database/bootstrap/00-role-and-database.sql`. Reset: `scripts/reset-database.sh` (destructive, asks first). | AI | APPROVED |
| D-094 | **Test tenants use the `test_` prefix**, so their schemas are `org_test_*`, which `scripts/cleanup-test-tenants.sh` drops after confirmation. | AI | APPROVED |
| D-095 | **The tenant resolver never throws.** Hibernate 6.6 calls it eagerly inside `withOptions()`, even when an explicit `.tenantIdentifier()` follows. Outside a request it returns `NO_TENANT`, which `TenantConnectionProvider` always rejects, so behaviour is still fail-closed. Found by `TenantSchemaRoutingIT`. | AI | APPROVED |
| D-096 | **`TenantSchemaRoutingIT` tests the Hibernate wiring against the real database:** each tenant sees only its own schema, the `public` AAA tables are invisible from a tenant session, the search_path survives a rollback, connections are reused across tenants without leaking, and unknown tenants fail. | AI | APPROVED |
| D-097 | **Login is by email and password only** (my decision, 2026-12-12). The login API takes `{"email","password"}`; the email is format-checked (400 otherwise) and matched case-insensitively against the unique `lower(email)` index. Usernames stay part of the account (shown in the UI, unique) but are no longer a login identifier. The generic message is now "Invalid email or password". | ME | APPROVED |
| D-098 | **Tenant schema name = `db` + organization id without hyphens** (my decision, 2026-12-12), e.g. `db4ae6ac9611374813ab664c68341aaae1` (34 characters). The name depends only on the server-generated UUID, never on user input. **Organization names are no longer unique**: two customers may use the same name, and the `slug` column is gone. Applied by migration `V2__schema_name_from_org_id.sql`, which renamed existing schemas and added `CHECK (schema_name = 'db' \|\| replace(tenant_id::text,'-',''))`. Replaces the `org_<slug>` naming of D-092. | ME | APPROVED |
| D-099 | **Applied migrations are never edited**, not even comments: change the schema with a new `V<n>__` file. Enforced by `MigrationChecksumTest`, which recomputes Flyway's CRC32 checksum of every migration and compares it with a pinned value; a new migration must be pinned deliberately. See R-006 for why. | AI | APPROVED |

### Change: recruitment core (HR and recruiters only) (2026-12-12)

Agreed in review on 2026-12-12. Candidates are records only: they never log in. My rough DDL (`AAAUser`, `user_organization`, `AAALogin`, `AAARole`, `CandidatesCore`, team, job and application tables) was mapped onto the model below.

| ID | Decision | Origin | Status |
|---|---|---|---|
| D-100 | **Only HR and recruiters log in.** There is no candidate login or portal; a candidate is a record. HR = role `ADMIN`, recruiter = role `RECRUITER`. `VIEWER` stays in the enum and the database CHECK but is not offered anywhere. | ME | APPROVED |
| D-101 | **One HR per company:** the person who signs up. HR creates only recruiters. | ME | APPROVED |
| D-102 | **HR creates recruiters with a temporary password.** `users.must_change_password` (control-plane `V3`) is set; until the recruiter changes it, every `tenant` endpoint returns 403 `PASSWORD_CHANGE_REQUIRED`. `POST /api/auth/change-password` (current + new password) clears it and rotates the session id. No disable or reset feature for now. | ME | APPROVED |
| D-103 | **One email = one account.** Adding a recruiter whose email already exists returns 409; existing accounts are never attached to another company. | ME | APPROVED |
| D-104 | **My DDL mapped:** `AAAUser` = `users`; `user_organization` = `organizations` + `user_organizations` (role lives here); `tenant_schema_registry` unchanged; `AAALogin` and `AAARole` dropped (login and roles are needed before the company schema is known); `CandidatesCore` = `candidates` without `RoleName`/`candidate_name`; team information = `teams` + `team_members`; `job_postings` = `jobs`; job applications = `candidate_jobs`; `job_request` dropped (no approval step). | ME | APPROVED |
| D-105 | **Tenant tables (tenant `V1__company_schema.sql`, D-116):** `teams`, `team_members`, `jobs`, `candidates`, `candidate_jobs` (section 3.9). User ids from `public` are stored without a foreign key: tenant connections cannot see `public`. | AI | APPROVED |
| D-106 | **Teams:** name unique per company regardless of case. HR creates teams and assigns recruiters to one or more teams. A recruiter can add a team from the candidate form and is added to it automatically. | ME | CHANGED by D-114 (recruiters no longer create teams) |
| D-107 | **Visibility:** HR sees every candidate. A recruiter sees and edits only candidates in their own teams ("My candidates"); others return 404. A recruiter creates candidates and jobs only for their own teams. | ME | APPROVED |
| D-108 | **Applications:** HR and recruiters can link a candidate to OPEN jobs and remove links (create and edit the application). **Only HR changes an application status** (Applied, Interview in progress, Selected, Rejected) **and a job status** (Open, Closed). A closed job cannot be newly linked. | ME | APPROVED |
| D-109 | **Candidate fields:** first and last name, email (unique per company), phone, years of experience, skills, current company, location, notes, team. Skills are stored lower-case in `TEXT[]` so filtering is exact. Duplicate email returns 409. | ME | APPROVED |
| D-110 | **Search is simple `WHERE ... AND`**, every value a bind parameter: name, email, phone, location and current company (contains, case-insensitive), skill (exact), experience range, team, job, application status. Paged, newest first. No full-text extension. *Scaling note:* "contains" filters scan; `pg_trgm` indexes are the next step. | ME | APPROVED |
| D-111 | **Delete is a hard delete, HR only**, after a confirmation in the UI; application links go with it (`ON DELETE CASCADE`) and the delete is audited. | ME | APPROVED |
| D-112 | **Dashboard left empty** until the core logic is done. | ME | APPROVED |
| D-114 | **Only HR creates teams and jobs; recruiters only create candidates** (my change, 2026-12-12). `POST /api/teams` and `POST /api/jobs` are HR only (403 for recruiters), and the candidate form shows "+ New team" / "+ New job" to HR only. A recruiter always has at least one team: adding a recruiter or changing their teams with an empty list returns 400. Recruiters still edit the candidates of their own teams (D-107). | ME | APPROVED |
| D-115 | **Clean-up after the flow change** (my request, 2026-12-13). Removed what the HR/recruiter flow can no longer reach: tenant switching (`POST /api/auth/select-tenant`, the organization picker and the membership list in the session), because one email = one account means one company per user; login now requires exactly one active company and refuses otherwise (fail closed). Role `VIEWER` removed from the code and from the database rule (control-plane `V4`). Unused `AuditAction.RATE_LIMITED`, unused `AppContext` fields, unused service methods, CSS and the Ember blueprint README were removed. **Kept on purpose:** `AuditAction.TENANT_SELECT`, because existing audit rows use it and audit rows are append-only; Hibernate could not read them if the value disappeared. | ME | APPROVED |
| D-116 | **Migrations squashed into one baseline each** (my request, 2026-12-13). The six files (control-plane V1–V4, tenant V1–V2) became `db/controlplane/V1__control_plane.sql` and `db/tenant/V1__company_schema.sql`, holding the final schema. Allowed only because the `candidatelite` database was dropped and recreated in the same step (no environment had the old history) and fresh demo data was loaded with `deployment/tomcat/scripts/seed-demo-data.sh`. From now on the two files are applied and immutable again (D-099): every change is a new `V2__…` file. | ME | APPROVED |
| D-117 | **The Tomcat folder is the deliverable** (my request, 2026-12-13). `deployment/tomcat/` mirrors Tomcat's layout and `deploy.sh` copies it in: `bin/tomcat.sh` (start/stop/status/log), `scripts/setup-database.sh` (role, database and `conf/candidatelite.properties` with a generated password), `scripts/reset-database.sh`, `scripts/seed-demo-data.sh`, and the bootstrap SQL under `scripts/sql/`. The dev `scripts/tomcat.sh` and `scripts/reset-database.sh` call the same files, so there is one copy of each. `scripts/package-tomcat.sh` builds the zip for the interviewer without the real properties file, plus the PDF run guide. Linux and macOS (bash); Windows through WSL. | ME | APPROVED |
| D-118 | **A candidate always applies for at least one job** (my change, 2026-12-13). Creating or editing a candidate without a job is refused with 400 `jobIds: Select at least one job` (`InputValidator.requiredUuids` in `CandidateController`); the form checks it first and only sends jobs of the selected team. Candidates saved before this rule may have no job until their next edit. | ME | APPROVED |
| D-119 | **Java bundled inside Tomcat; PostgreSQL is the only requirement** (my request, 2026-12-13). `jre/linux-x64`, `jre/macos-aarch64`, `jre/macos-x64` hold Azul Zulu 17 JREs (same build as `../jdk17`), fetched by `scripts/fetch-java-runtimes.sh` with pinned SHA-256. `bin/java-home.sh` picks one by `uname` and is sourced by `setenv.sh`, `tomcat.sh` and the seed script, so the bundled runtime wins over any installed Java. The demo-data loader moved from Python to `scripts/seed/SeedDemoData.java` (JDK classes only), compiled by `deploy.sh`. `../jdk17` stays for building (Maven needs a full JDK). The zip grows to about 200 MB. | ME | APPROVED |
| D-120 | **HTTPS only, self-signed certificate** (my request, 2026-12-13). Tomcat's 8443 connector (JSSE, `TLSv1.2+TLSv1.3`, HTTP/2) serves a PEM key and certificate from `conf/ssl/`: RSA 3072, SHA-256, valid 365 days, SAN `localhost`, `127.0.0.1`, `::1`, made with the machine's `openssl` by `scripts/create-certificate.sh` (`bin/tomcat.sh start` runs it when missing; `--force` renews). `web.xml` requires `CONFIDENTIAL` transport, so port 8080 only redirects to 8443; `session.cookie.secure=true`. Clients trust exactly this certificate (`curl --cacert`, `SeedDemoData`, IT `ApiClient`), never "trust all". The key is per machine and never packaged. No HSTS: it would pin every app on `localhost` to HTTPS. | ME | APPROVED |
| D-121 | **Application log in Tomcat, written by Logback** (my request, 2026-12-13). `conf/candidatelite-logback.xml` (passed in by `bin/setenv.sh` as `-Dlogback.configurationFile`, re-read every 30 s) writes `logs/application.log`, a new file each day, 30 days kept; `catalina.out` keeps only WARN and ERROR. Every line carries request id, user, company and client IP (MDC). No new Java classes: only `LOG` fields and log lines. INFO logs every request and operation with its status, every create/update/delete (ids only) and sign-in/sign-out; WARN logs security events: wrong password, unknown email, account locked after 5 failures (possible password guessing), login while locked, session cookie expired or invalid (the user must log in again), CSRF failure, access denied by role or company, unknown endpoints (probing), malformed JSON; every `catch` logs (ERROR for infrastructure, DEBUG for expected validation). DEBUG adds reads and rule matches. Rate limiting is Tomcat's own `RateLimitFilter`, first in `web.xml`: 300 API requests per IP per 60 s (Tomcat rounds this to 328 per 65 s), then 429; its warnings reach `application.log` through the app's `logging.properties` and `jul-to-slf4j`. Never logged: passwords, tokens, emails at login, candidate personal data, raw JSON parser messages (they could quote a password). | ME | APPROVED |
| D-122 | **Backend code in one jar** (my request, 2026-12-13). The WAR plugin's `archiveClasses` packs our compiled classes and resources (`security.xml`, Camel routes, Hibernate and logging config, Flyway migrations) into `WEB-INF/lib/candidatelite-<version>.jar` instead of loose files in `WEB-INF/classes`. Pure packaging: no code change; Flyway, Camel and Tomcat's JULI read the same files from the jar. | ME | APPROVED |
| D-123 | **Automated tests ship inside Tomcat** (my request, 2026-12-13). `automated_testcase/` holds the compiled tests (`lib/candidatelite-tests.jar`), the JUnit console runner and Mockito, the test sources (`src/`), `run-tests.sh [unit|integration|all]` and `cleanup-test-data.sh` (removes only `test_*` companies, then restarts). Tests run on the bundled JRE against the application's own `webapps/ROOT/WEB-INF/lib`, so no Maven or JDK is needed; Mockito runs as a `-javaagent` because a JRE cannot self-attach. `scripts/build-test-bundle.sh` (called by `deploy.sh`) rebuilds it, so the tests always match the deployed WAR. `MigrationChecksumTest` now reads the migrations from the classpath (what Flyway runs) instead of `src/`. | ME | APPROVED |
| D-124 | **Readable HTML test reports and a REST Assured API suite** (my request, 2026-12-13). A JUnit listener (`src/test/.../report`, registered through `META-INF/services`, active only when `-Dcandidatelite.report` is set) writes one self-contained HTML page per run: a pass/fail banner, totals, each test as a sentence made from its method name, grouped by what the class proves, and failures with the reason and a folded stack trace. It replaces the JUnit XML output. The API suite (`src/test/.../api`, classes `*ApiSpec`, 45 tests, REST Assured 5.5.6) covers all 21 operations against the live app, trusting only `conf/ssl/candidatelite.crt`; its report also lists every HTTP call (method, path, status, time, bodies) with passwords and CSRF tokens masked. `run-tests.sh api` runs it. It is kept apart from the default run because one IP may make about 300 API calls a minute (Tomcat's rate limit), which both suites together exceed. `quickstart.sh --with-tests` waits 65 s between them. Karate was considered (readable feature files), but its 75 MB standalone jar was not used. | ME | APPROVED |
| D-125 | **The zip bundles its HTTPS certificate** (my request, 2026-12-13; amends D-120). The interviewer's machine must not need `openssl`. `scripts/package-tomcat.sh` makes a new self-signed localhost key and certificate for every zip (RSA 3072, valid 825 days, same SANs as D-120) in a temporary folder and adds them as `conf/ssl/` (folder 700, key 600). The developer's own key is still never packaged. `quickstart.sh` checks only `psql` and `curl`. `create-certificate.sh` still runs when the files are missing, and `--force` replaces them. Accepted trade-off: everyone with the zip has the same private key. It is a localhost-only demo certificate that nothing trusts beyond the one-time browser exception. | ME | APPROVED |
| D-113 | **UI:** HR side tabs Dashboard, Candidates, Settings (Recruiters, Teams, Jobs, Password). Recruiter side tabs New candidate, My candidates, Settings (Password only). Sign-up is HR sign-up. | ME | APPROVED |

### Database roles and secrets

| ID | Decision | Origin | Status |
|---|---|---|---|
| D-060 | **One app role, `candidatelite_app`:** `LOGIN CREATEDB NOSUPERUSER NOCREATEROLE`. It owns `candidate_control_plane` and the tenant databases it creates. I create it myself with `sudo -u postgres psql -f database/bootstrap/00-role-and-control-plane.sql`. | AI | SUPERSEDED by D-093 |
| D-061 | **Secrets live outside Git and outside the WAR,** in `$CATALINA_BASE/conf/candidatelite.properties` or environment variables. `tenant_database_registry.connection_config_ref` is a key into that config (for example `default`), never a credential. | AI | APPROVED |
| D-062 | **Test tenants use a `test_` prefix.** `scripts/cleanup-test-tenants.sh` drops only databases matching `candidate_org_test_%`, and only after I confirm. | AI | SUPERSEDED by D-094 |

---

## 3. AAA Data Model (control plane: schema `public` of database `candidatelite`)

**Conventions**
- Primary keys for users and organizations are `UUID` (`gen_random_uuid()`, built into PostgreSQL 13+). They cannot be guessed or enumerated, and they stay unique across all databases. `audit_logs` uses a `BIGINT` identity key because it grows fast and is read in time order.
- Timestamps are `TIMESTAMPTZ`, stored in UTC, defaulting to `now()`. A trigger maintains `updated_at`.
- Enumerations are `VARCHAR` with a `CHECK` constraint, not PostgreSQL `ENUM` types, which are awkward to change. They map to Java enums.
- Case-insensitive uniqueness uses unique indexes on `lower(column)`, so no `citext` extension is needed.

### 3.1 Entity relationships

```mermaid
erDiagram
    users ||--o{ user_organizations : "has"
    organizations ||--o{ user_organizations : "has"
    organizations ||--|| tenant_schema_registry : "stored in"
    users |o--o{ audit_logs : "performed"
    organizations |o--o{ audit_logs : "within"
    users |o--o{ organizations : "created"
```

### 3.2 `users` (Authentication)

| Column | Type | Constraints / notes |
|---|---|---|
| `id` | UUID | PK, default `gen_random_uuid()` |
| `username` | VARCHAR(50) | NOT NULL, unique on `lower(username)`, pattern `^[A-Za-z0-9._-]{3,50}$` |
| `email` | VARCHAR(254) | NOT NULL, unique on `lower(email)` |
| `full_name` | VARCHAR(100) | NOT NULL. Shown in the profile menu. *(Not in spec; added.)* |
| `password_hash` | VARCHAR(100) | NOT NULL. A BCrypt hash is 60 characters; the extra room allows changing the algorithm later. |
| `status` | VARCHAR(16) | NOT NULL, default `ACTIVE`, CHECK in (`ACTIVE`, `INACTIVE`, `LOCKED`) |
| `failed_login_attempts` | INT | NOT NULL, default 0 *(added, D-045)* |
| `locked_until` | TIMESTAMPTZ | NULL *(added, D-045)* |
| `last_login_at` | TIMESTAMPTZ | NULL *(added)* |
| `created_at` / `updated_at` | TIMESTAMPTZ | NOT NULL, default `now()` |

### 3.3 `organizations`

| Column | Type | Constraints / notes |
|---|---|---|
| `id` | UUID | PK. **This is the tenant ID** used by Hibernate and `TenantContext`. |
| `organization_name` | VARCHAR(100) | NOT NULL. **Not unique** (D-098); non-unique index on `lower(organization_name)`. |
| `status` | VARCHAR(16) | NOT NULL, CHECK in (`PROVISIONING`, `ACTIVE`, `SUSPENDED`, `FAILED`) |
| `created_by` | UUID | FK → `users(id)`, NULL allowed |
| `created_at` / `updated_at` | TIMESTAMPTZ | NOT NULL |

> **Deviation from spec:** the spec lists `database_name` in both `organizations` and the registry. The tenant's location (now `schema_name`, D-090) is stored **only in the registry**, so the two copies can never disagree.

### 3.4 `user_organizations` (Authorization)

| Column | Type | Constraints / notes |
|---|---|---|
| `user_id` | UUID | FK → `users(id)` ON DELETE CASCADE |
| `organization_id` | UUID | FK → `organizations(id)` ON DELETE CASCADE |
| `role` | VARCHAR(16) | NOT NULL, CHECK in (`ADMIN`, `RECRUITER`) (D-115, D-116) |
| `membership_status` | VARCHAR(16) | NOT NULL, default `ACTIVE`, CHECK in (`ACTIVE`, `INVITED`, `SUSPENDED`) |
| `added_by` | UUID | FK → `users(id)`, NULL for the organization's creator *(added)* |
| `created_at` / `updated_at` | TIMESTAMPTZ | NOT NULL |
| | | **PK (`user_id`, `organization_id`)**, plus an index on `organization_id` for member lists |

### 3.5 `tenant_schema_registry` (changed by D-090)

| Column | Type | Constraints / notes |
|---|---|---|
| `tenant_id` | UUID | PK, FK → `organizations(id)` |
| `schema_name` | VARCHAR(63) | NOT NULL, UNIQUE, CHECK `schema_name = 'db' \|\| replace(tenant_id::text, '-', '')` (D-098) |
| `connection_config_ref` | VARCHAR(50) | NOT NULL, default `'default'`. Which database server hosts the schema (key into the external config, D-061). Only `default` exists today; keeps the door open to spreading tenants over servers. |
| `schema_version` | VARCHAR(20) | NULL. Last Flyway version applied to this tenant schema |
| `status` | VARCHAR(16) | NOT NULL, CHECK in (`PROVISIONING`, `ACTIVE`, `SUSPENDED`, `FAILED`) |
| `created_at` / `updated_at` | TIMESTAMPTZ | NOT NULL |

At startup, `TenantSchemaRegistry` migrates and verifies every `ACTIVE` schema and keeps the map tenant id → schema name. Any tenant id it doesn't know raises `UnknownTenantException` (returned as 403). There is no default or fallback schema.

### 3.6 `audit_logs` (Accounting)

| Column | Type | Constraints / notes |
|---|---|---|
| `id` | BIGINT | PK, `GENERATED ALWAYS AS IDENTITY` |
| `user_id` | UUID | FK → `users(id)` ON DELETE SET NULL. NULL allowed (unknown user at login). |
| `tenant_id` | UUID | FK → `organizations(id)` ON DELETE SET NULL. NULL allowed (before a tenant is chosen). |
| `action` | VARCHAR(40) | NOT NULL. Checked against a Java enum: `SIGNUP`, `LOGIN_SUCCESS`, `LOGIN_FAILURE`, `LOGOUT`, `TENANT_SELECT`, `MEMBER_ADD`, `ACCESS_DENIED`, `RATE_LIMITED`, `CANDIDATE_CREATE`, `CANDIDATE_UPDATE`, `CANDIDATE_DELETE`. There is no DB `CHECK`, so new actions need no migration. |
| `resource_type` | VARCHAR(40) | NULL, e.g. `USER`, `ORGANIZATION`, `CANDIDATE` |
| `resource_id` | VARCHAR(64) | NULL. Text, because resources in tenant databases may use any key type. |
| `outcome` | VARCHAR(16) | NOT NULL, CHECK in (`SUCCESS`, `DENIED`, `FAILURE`) |
| `ip_address` | INET | NULL |
| `user_agent` | VARCHAR(255) | NULL, truncated *(added)* |
| `request_id` | VARCHAR(36) | NULL. Matches the MDC `requestId` in the logs *(added)* |
| `details` | JSONB | NULL. Small, non-sensitive context, e.g. `{"reason":"BAD_PASSWORD"}` *(added)* |
| `created_at` | TIMESTAMPTZ | NOT NULL, default `now()` |

Indexes: (`tenant_id`, `created_at DESC`) for the Audit view, and (`user_id`, `created_at DESC`). A trigger blocks UPDATE and DELETE (D-053).

> **Scaling note:** this is the fastest-growing table. Options: partition by month (`PARTITION BY RANGE (created_at)`), archive old partitions, or stream rows to a log store.

### 3.7 Permission matrix (`security.xml`, D-049, updated by D-100 to D-113)

| Endpoint | HR (`ADMIN`) | Recruiter | Public |
|---|:-:|:-:|:-:|
| `POST /api/auth/signup`, `POST /api/auth/login`, `GET /api/health` | | | ✅ |
| `GET /api/auth/me`, `POST /api/auth/logout`, `POST /api/auth/change-password` | ✅ | ✅ | |
| `GET /api/candidates`, `GET /api/candidates/{id}`, `POST /api/candidates`, `PUT /api/candidates/{id}` | ✅ all | ✅ own teams | |
| `DELETE /api/candidates/{id}` | ✅ | ❌ | |
| `PUT /api/candidates/{id}/jobs/{jobId}/status` (application status) | ✅ | ❌ | |
| `GET /api/teams`, `GET /api/jobs` | ✅ all | ✅ own teams | |
| `POST /api/teams`, `POST /api/jobs` (D-114) | ✅ | ❌ | |
| `PUT /api/jobs/{id}/status` | ✅ | ❌ | |
| `GET /api/org/members`, `POST /api/org/members`, `PUT /api/org/members/{userId}/teams` | ✅ | ❌ | |
| `GET /api/audit-logs` (current company only) | ✅ | ❌ | |

Endpoint-level roles are enforced by `AuthorizationFilter`; "own teams" is enforced in the services (row level), and a row outside the recruiter's teams returns 404.

### 3.8 How tenant services use the AAA module

- `TenantContext` (tenant id and role) is set and verified before a controller runs.
- Tenant sessions: `tenantSessionFactory.withOptions().tenantIdentifier(tenantId.toString()).openSession()`, wrapped by `TenantSessions`.
- `AuditService.record(...)` fills in user, tenant, IP and request id.
- Tenant migrations are in `backend/src/main/resources/db/tenant/`; Flyway applies them to every `db<organization id>` schema at sign-up and at startup.

### 3.9 Company schema tables (tenant `V1__company_schema.sql`, D-105, D-116)

| Table | Columns | Keys and rules |
|---|---|---|
| `teams` | id, name, created_by, created_at | unique `lower(name)` |
| `team_members` | team_id, user_id, added_by, created_at | PK (team_id, user_id); `user_id` = `public.users.id` (no FK) |
| `jobs` | id, title, team_id, status OPEN/CLOSED, created_by, created_at, updated_at | FK team; unique (team_id, `lower(title)`) |
| `candidates` | id, first_name, last_name, email, phone, years_of_experience, skills `TEXT[]`, current_company, location, notes, team_id, created_by, created_at, updated_at | FK team; unique `lower(email)`; indexes on team, created_at, experience; GIN on skills |
| `candidate_jobs` | candidate_id, job_id, status, created_by, created_at, updated_at | PK (candidate_id, job_id); candidate FK `ON DELETE CASCADE`; index (job_id, status) |

---

## 4. Rejected AI suggestions and deviations from the spec

| ID | What | Decision and reason |
|---|---|---|
| R-001 | Spec: sign-up can select an existing organization | Rejected, because it lets anyone join any organization (D-040). |
| R-002 | Spec: `database_name` stored in two tables | Stored in the registry only (section 3.3). |
| R-006 | AI mistake during D-098 | While updating comments the AI edited the already-applied tenant `V1` migration, and later appended a note to the already-applied `V2`. Flyway's checksum validation caught both: the existing tenant could not register, then the app refused to start. Fixed by restoring the original files, and prevented by D-099. Lesson: treat applied migrations as immutable. |
| R-005 | Spec: database-per-tenant (`candidate_org_*` databases, one pool each) | **My decision after review:** schema-per-tenant in one database (D-090 to D-096). |
| R-003 | Spec: `roles` / `permissions` tables | Replaced by fixed roles plus `security.xml` (D-049). |
| R-004 | AI-generated `autofocus` on the first login and sign-up field | Removed: the Ember template linter flags it as an accessibility problem (it moves focus without warning). |
| R-007 | AI mistake while building the recruitment core | The AI added the `change-password` rule to `security.xml` and the controller, but not the Camel route, so the endpoint passed the security filters and then got Tomcat's HTML 404. Found by the integration tests. Fixed, and prevented by `RouteSecurityConsistencyTest` (every route has a rule and every rule has a route), which was checked to fail without the route. |
| R-008 | Bug from Slice 1 found during the browser check | Opening `/signup` directly in a fresh tab sent the user to `/login`: the boot-time session check got 401 and the api service redirected before any route was active. Fixed: the api service never redirects for `/api/auth/me`; its callers decide. |
| | *My own rejections of AI suggestions go here as we work.* | |

---

## 5. Open items

- [x] AAA decisions D-041 to D-054 and D-062 approved (2026-12-11, start of Slice 1).
- [x] PostgreSQL bootstrap run: role `candidatelite_app` (CREATEDB); the secret is in Tomcat's `conf/candidatelite.properties` (mode 600). 2026-12-12: switched to database `candidatelite` (D-093); the old `candidate_org_*` databases were dropped.
- [ ] **Me:** `candidate_control_plane` (old, unused) is still there because an open `psql` session as `postgres` holds it. Close it, then: `DROP DATABASE candidate_control_plane;`
- [x] Versions checked: Camel 4.22.3 (Java 17), Hibernate 6.6.59, Flyway 13.14 (works with PostgreSQL 14.24), HikariCP 7.1, pgjdbc 42.7.15, Ember 7.4 on Node 22.24.
- [x] Candidate data model, search and permissions agreed (D-100 to D-113, 2026-12-12); built by the AI on my request.
- [ ] **Me:** decide D-082 (are login failures visible to org admins?).
- [ ] **Slice 2:** rate limits (Bucket4j) in `security.xml`, ESAPI validation rules.
- [ ] **Slice 3:** product shell (top bar, side panel, Dashboard with Chart.js, Audit, Report, Settings).
- [ ] **Slice 4:** documentation set (`architecture.md`, `security.md`, `multi-tenancy.md`, `setup.md`, `ai-usage.md`).

## 6. Slice 1 verification (2026-12-11)

- `./mvnw verify -Pit`: **46 tests passed** (27 unit, 19 HTTP integration against the deployed app on the bundled Tomcat).
- After the schema-per-tenant change (2026-12-12): **53 tests passed** (29 unit, 24 integration, including `TenantSchemaRoutingIT`). The database was then reset to empty for manual sign-up testing.
- Covered: sign-up (user, organization, tenant DB and audit row), validation 400, malformed JSON 400, duplicate 409, login 200 with session-id regeneration, bad password 401 (audited), unknown user gets the same 401, unauthenticated 401, forged or expired session 401, logout invalidates the session (old id replayed gets 401), CSRF 403, lockout after 5 failures, no header echo, 404/405, separate database per organization, forged tenant id 403, viewer gets 403 on admin endpoints, two-organization user must select a tenant (403 `TENANT_NOT_SELECTED`), switching changes the role, the audit log is scoped to its tenant.
- UI checked in headless Chrome: `/` redirects to `/login`, validation messages, bad credentials, sign-up then home, logout, protected URL redirects to `/login`, cookie cleared redirects to `/login`, deep link redirects to `/login`.

## 7. Recruitment core verification (2026-12-12)

- `./mvnw verify -Pit`: **78 tests passed** (40 unit, 38 HTTP integration against the deployed app).
- New unit tests: `CandidateQueryTest` (AND conditions, bind parameters only, LIKE wildcards matched literally), new `InputValidator` cases, `RouteSecurityConsistencyTest`, migrations pinned in `MigrationChecksumTest`.
- New integration tests (`RecruitmentIT`, 12): temporary password blocks tenant endpoints until changed (session id rotated, old password rejected); HR lists recruiters with teams and reassigns them; recruiter adds a team (auto-joined, unique name) and a job inline; recruiter cannot use another team's team or jobs; only HR opens/closes jobs; a closed job cannot be newly linked but an existing link stays; candidate CRUD with applications; only HR changes an application status and deletes; duplicate email 409 regardless of case; validation 400 per field; recruiter sees only own-team candidates (404 otherwise); search combines criteria with AND (name, skill, experience range, team, job + status, email, paging, literal `%`); another company sees none of these candidates.
- `TenantAccessIT` updated: recruiter cannot use HR endpoints; adding a recruiter validates input and rejects an existing email (409); the two-organization switching test now creates its second membership directly in the database, because the API no longer allows it (D-103).
- Existing company schemas were migrated to tenant `v2` at startup.
- UI checked in headless Chrome: HR sign-up lands on the empty Dashboard; Settings → Recruiters adds a recruiter with an inline new team; Settings → Jobs creates a job; HR adds a candidate; search by skill; HR changes an application status; recruiter is held on the change-password screen (deep link blocked); after the change lands on New candidate; HR pages redirect; recruiter adds a candidate with an inline new team and job; My candidates shows own teams, no delete button, read-only status; HR deletes from the list; no JavaScript errors.
