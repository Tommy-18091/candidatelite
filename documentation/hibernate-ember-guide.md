# CandidateLite: how Hibernate and Ember are wired, and how to debug them

This is a study guide for explaining and debugging the project in an interview. Read it top to
bottom once, then keep sections 5 (debugging) and 6 (questions) open while you practise.
Paths are relative to `development-files/`. Java classes are in `backend/src/main/java/com/candidatelite/`.

---

## 0. The 30-second explanation

> CandidateLite is a multi-tenant recruitment app. HR signs up and gets a private PostgreSQL
> schema for the company; HR adds recruiters, recruiters enter candidates, HR searches and decides.
> The backend is plain Jakarta Servlet on Tomcat, no Spring: servlet filters do authentication,
> CSRF, tenant resolution and role checks from `security.xml`, Apache Camel routes each REST call to
> a controller, and Hibernate talks to PostgreSQL through two SessionFactories: one for the shared
> `public` schema (users, companies, audit) and one multi-tenant factory that switches the
> connection's schema per company. Flyway owns the database schema. The UI is Ember 7 (Vite, GJS
> components) with two small services: `api` for every HTTP call and `session` for who is logged in.

---

## 1. The big picture

```
Browser (Ember app, same origin)                    Tomcat 10.1 (Jakarta Servlet 6)
────────────────────────────────                    ───────────────────────────────────────────
 router.js ─ routes/ ─ templates/                    web.xml
      │            (guards)                            │
 components/ ── services/api.js ── fetch('/api/...') ─▶ RequestContextFilter   request id, match security.xml rule (404/405)
                 (cookie + X-CSRF-Token)               AuthenticationFilter    HttpSession → user id (401), temp-password gate
                services/session.js                    CsrfFilter              X-CSRF-Token == session token (403)
                 (user, company, role)                 TenantResolutionFilter  company id from session → TenantContext
                                                       AuthorizationFilter     role allowed by the rule? (403)
                                                       CamelServlet (/api/*)   camel-routes.xml: routeId = operation
                                                         └─ CentralDispatcher → ControllerFactory → XxxController
                                                               └─ XxxService (transactions, business rules)
                                                                    └─ XxxDao (HQL on a Hibernate Session)
                                                                         │
                     ┌───────────────────────────────────────────────────┴───────────────┐
                     ▼                                                                   ▼
           control-plane SessionFactory                                  tenant SessionFactory (multi-tenant)
           (hibernate.cfg.xml, pool "control-plane",                     (hibernate-tenant.cfg.xml, pool "tenants",
            search_path = public)                                         search_path = db<company id>, set per session)
                     │                                                                   │
                     ▼                                                                   ▼
        PostgreSQL database "candidatelite":  schema public  (users, organizations, user_organizations,
                                                              tenant_schema_registry, audit_logs)
                                              schema db<id>  (teams, team_members, jobs, candidates,
                                                              candidate_jobs, tenant_metadata), one per company
```

### One request end to end: a recruiter saves a new candidate

Learn this one by heart; every other request is a variation of it.

| # | Where | What happens |
|---|---|---|
| 1 | `frontend/app/components/candidate-form.gjs` → `submit` | Validates quickly in the browser, builds the JSON with `payload()`, calls `this.api.post('/api/candidates', …)`. |
| 2 | `frontend/app/services/api.js` → `request` | `fetch` with `credentials: 'include'` (sends the `JSESSIONID` cookie) and header `X-CSRF-Token` (from the session service). |
| 3 | `security/RequestContextFilter` | Gives the request an id (`X-Request-Id` response header, `req=` in logs), finds the `security.xml` rule for `POST /api/candidates`. No rule = 404, wrong method = 405. |
| 4 | `authentication/AuthenticationFilter` | Reads the user id from the Tomcat `HttpSession`, checks the account is still ACTIVE (401 otherwise). If the temporary password is not changed yet: 403 `PASSWORD_CHANGE_REQUIRED`. |
| 5 | `security/CsrfFilter` | Header token must equal the token stored in the session (403 `CSRF_TOKEN_INVALID`). |
| 6 | `tenant/TenantResolutionFilter` | Company id from the **session** (never from the client), re-checks the membership in the control plane, puts `TenantInfo(companyId, role)` in the `TenantContext` ThreadLocal, clears it in `finally`. |
| 7 | `security/AuthorizationFilter` | Rule says `roles="ADMIN,RECRUITER"`: a recruiter may pass (403 `FORBIDDEN` otherwise). |
| 8 | `camel-routes.xml` + `CamelServlet` | `<post routeId="candidates.create">` → `direct:dispatch`. |
| 9 | `dispatcher/CentralDispatcher` | Operation key = route id; asks `ControllerFactory` for the action; wraps the servlet request as `ApiRequest`; turns the result or exception into JSON (`ExceptionMapper`). |
| 10 | `controller/CandidateController.create` | `request.bodyAs(CandidateRequest.class)` (Jackson; unknown fields = 400), `InputValidator` normalises every field and collects all errors into one 400. |
| 11 | `service/CandidateService.save` | `tenants.fromTransaction(companyId, s -> …)`: loads the team (must be one of the recruiter's teams), checks the email is free, creates `Candidate`, adds `CandidateJob` rows, `persist`. |
| 12 | `tenant/TenantSessions` → Hibernate | Opens a session with tenant id = company id → `TenantConnectionProvider.getConnection` → `setSchema("db…")`. On commit Hibernate flushes: `INSERT INTO candidates…`, `INSERT INTO candidate_jobs…`. |
| 13 | `CandidateService` (after commit) | `audit.record(CANDIDATE_CREATE…)` in its own control-plane transaction; then `get()` re-reads the candidate with a fetch join and looks up the creator's name in `public.users`. |
| 14 | Back in the browser | `{"data": {...}}` → `candidate-form` shows "… was added", resets the form; on error `ApiError.fields` puts the messages under the right inputs. |

---

## 2. Hibernate in this project

### 2.1 The five ideas you must be able to explain

| Idea | One-line explanation | In this project |
|---|---|---|
| **SessionFactory** | Built once at startup from the mappings; expensive, thread-safe, one per database setup. | Two: `HibernateFactory.controlPlane(...)` and `HibernateFactory.tenants(...)`, built in `AppBootstrapListener`. |
| **Session** | A unit of work: one connection, one *persistence context* (first-level cache of the entities it loaded). Not thread-safe, short-lived. | Opened per service call by `sessionFactory.fromTransaction(...)` or `TenantSessions.fromTransaction(...)`. |
| **Transaction** | Begin → work → commit (flush SQL) or rollback. | Services own transactions; DAOs only receive a `Session`. |
| **Entity states** | *transient* (new object) → `persist` → *persistent* (tracked) → session closed → *detached*; `remove` → *removed*. | `new Candidate(...)` is transient; after `candidates.persist(s, c)` it is persistent; the `Detail` view is built from a detached object. |
| **Dirty checking** | At flush Hibernate compares each persistent entity with its snapshot and writes UPDATEs for changed fields. No `save()` call needed. | `JobService.setStatus`: `job.setStatus(status)` and nothing else; the commit writes the UPDATE. Same for `User.recordFailedLogin`. |

### 2.2 How it is set up (no Spring, no `persistence.xml`)

1. **Dependencies** (`backend/pom.xml`): `hibernate-core` 6.6, `HikariCP` (connection pool), `postgresql` (JDBC driver), `flyway-core` + `flyway-database-postgresql`.
2. **Configuration files** (`backend/src/main/resources/`):
   - `hibernate.cfg.xml`: dialect, `hbm2ddl.auto = none` (Flyway owns tables), UTC, and `<mapping class>` for `User`, `Organization`, `Membership`, `TenantSchema`, `AuditLog`.
   - `hibernate-tenant.cfg.xml`: same settings plus `Team`, `TeamMember`, `Job`, `Candidate`, `CandidateJob`.
   - No passwords in these files: the `DataSource` is passed in code.
3. **Pools** (`config/DataSourceFactory`): HikariCP with auto-commit off and an explicit driver class (Tomcat does not auto-register drivers inside a WAR). Pool `control-plane` uses schema `public`; pool `tenants` starts on the harmless schema `pg_catalog`.
4. **Building the factories** (`config/HibernateFactory`):
   - control plane: `new Configuration().configure("hibernate.cfg.xml")` + `JAKARTA_NON_JTA_DATASOURCE = pool`.
   - tenants: `configure("hibernate-tenant.cfg.xml")` + `MULTI_TENANT_CONNECTION_PROVIDER` + `MULTI_TENANT_IDENTIFIER_RESOLVER` + `ALLOW_METADATA_ON_BOOT = false` (there may be no company yet at startup).
5. **Startup order** (`config/AppBootstrapListener.contextInitialized`): config → pools → Flyway on `public` → control-plane factory → tenant registry + tenant factory → `security.xml` → services → register every ACTIVE company schema (Flyway per schema) → controllers → Camel. Any failure stops the deployment; `contextDestroyed` closes everything in reverse.

### 2.3 Entities: read `entity/Candidate.java` with this table

| Annotation | Why it is there |
|---|---|
| `@Entity @Table(name = "candidates")` | Maps the class to the table (unqualified: the schema comes from the connection). |
| `@Id` + id assigned in the constructor (`UUID.randomUUID()`) | The id exists before `persist`, so `CandidateJob` can use it immediately. No sequence round-trip. |
| `@Column(name = ..., nullable, length)` | Documentation of the column; Hibernate does not create it (Flyway does). |
| `@ManyToOne(fetch = LAZY) @JoinColumn(name = "team_id")` | Candidate → Team. LAZY: the team is loaded only when used, or eagerly with `join fetch`. |
| `@OneToMany(mappedBy = "candidate", cascade = ALL, orphanRemoval = true)` | Applications belong to the candidate: saved with it, deleted with it, and removing one from the list deletes the row. |
| `@EmbeddedId CandidateJobId` + `@MapsId("candidateId")` (in `CandidateJob`) | Composite primary key (candidate, job); the key columns are the same as the two foreign keys. |
| `@Enumerated(EnumType.STRING)` | Stores `APPLIED`, not `0`. Never use ORDINAL: reordering the enum would corrupt data. |
| `@JdbcTypeCode(SqlTypes.ARRAY)` on `String[] skills` | PostgreSQL `TEXT[]`; searched with HQL `array_contains(c.skills, :skill)`. |
| `@PrePersist` / `@PreUpdate` | Set `created_at` / `updated_at` in Java (control-plane tables use DB triggers instead; both work). |

Tenant entities never reference `User`: users live in another schema, so `created_by` is a plain
`UUID` without a foreign key, and names are looked up separately (`UserDao.fullNames`).

### 2.4 The transaction pattern (Controller → Service → DAO)

```java
// service/JobService.java
public JobView setStatus(Actor actor, UUID jobId, JobStatus status) {
    JobView view = tenants.fromTransaction(actor.tenantId(), s -> {      // 1 open session + begin
        Job job = jobs.findById(s, jobId)                                 // 2 SELECT ... join fetch team
                .orElseThrow(() -> ApiException.notFound("Job not found"));
        job.setStatus(status);                                            // 3 change a managed entity
        return JobView.of(job);                                           // 4 build the view inside
    });                                                                   // 5 flush (UPDATE) + commit + close
    audit.record(...);                                                    // 6 audit after commit
    return view;
}
```

Rules worth saying out loud:
- **The service decides the transaction boundary**, the DAO never commits. A DAO method is just a query on the `Session` it receives.
- **Build the response inside the transaction** (or fetch everything you need with `join fetch`). After the session closes, touching an unloaded LAZY field throws `LazyInitializationException`.
- **Slow work outside transactions**: BCrypt hashing in `AuthService.login`, `SignupService`, `RecruiterService` runs before/after, so a pooled connection is never held for ~250 ms.
- **Audit after commit, in its own transaction** (`AuditService`): a failed audit write is logged and never undoes the business change.

### 2.5 Queries

- **HQL with named parameters only**, e.g. `from Job j join fetch j.team where j.id = :id`. Values are bound, never concatenated (no SQL injection).
- **`join fetch`** loads the association in the same SELECT, which avoids N+1 queries (`CandidateDao.search` fetches `c.team`; `findDetailed` fetches team, applications and their jobs).
- **Projections** `select new com.candidatelite.dao.MemberSummary(...)` return records instead of entities, for read-only lists.
- **Dynamic search** (`dao/CandidateQuery`): each filled filter adds one fixed fragment (`c.yearsOfExperience >= :minExp`, …) joined by `and`; the values go into a parameter map. `LIKE` input is escaped so `50%` matches the text "50%". Unit-tested without a database in `CandidateQueryTest`.
- **Paging**: `setFirstResult(page * size).setMaxResults(size)` plus a separate `select count(c)` with the same `where`.
- **Row-level rule** (recruiters see only their teams) is just one more condition: `t.id in :scopeTeams`.

### 2.6 Multi-tenancy (schema per company): the part interviewers dig into

**The pieces**

| Class | Role |
|---|---|
| `tenant/TenantNames` | Schema name = `"db" + company UUID without hyphens`, checked against `^db[0-9a-f]{32}$`. Never built from user input. |
| `tenant/TenantProvisioner` | `CREATE SCHEMA` at sign-up (and `DROP … CASCADE` only to undo a failed sign-up). |
| `tenant/TenantMigrator` | Runs Flyway `db/tenant` on one schema (`schemas(name).defaultSchema(name)`, placeholder `${tenantId}`). |
| `tenant/TenantSchemaRegistry` | Map company id → verified schema name, plus the shared `tenants` pool. `register` = migrate + check `tenant_metadata.tenant_id` matches + add to the map. Unknown id → `UnknownTenantException` (no default schema). |
| `tenant/TenantConnectionProvider` | Hibernate asks it for a connection *for a tenant id*: borrow from the pool, `setSchema("db…")`, **commit immediately**; on release: rollback, `setSchema("pg_catalog")`, close. |
| `tenant/TenantIdentifierResolver` | Supplies the tenant id from `TenantContext`; returns the sentinel `NO_TENANT` outside a request (Hibernate 6.6 calls it eagerly), which the provider always rejects. |
| `tenant/TenantSessions` | `withOptions().tenantIdentifier(companyId.toString()).openSession()` + begin/commit/rollback. |
| `tenant/TenantResolutionFilter` + `TenantContext` | Per request: company id from the session → `ThreadLocal` → always cleared in `finally`. |

**Why commit right after `setSchema`?** Auto-commit is off, so `SET search_path` would be part of the
caller's transaction; if that transaction rolled back, PostgreSQL would also undo the schema switch
and the next statement would run in the wrong schema. Committing makes the switch independent.
`TenantSchemaRoutingIT` proves it.

**Why reset to `pg_catalog` on release?** The pool is shared by all companies. A returned connection
must not still point at company A when company B borrows it.

**Sign-up flow** (`service/SignupService.signup`): hash password → one control-plane transaction
(user, organization, `tenant_schema_registry` row, ADMIN membership; status PROVISIONING) →
`CREATE SCHEMA` → `registry.register` (Flyway + ownership check) → mark ACTIVE. If anything after the
first transaction fails: drop the schema and delete the rows (compensation), return 500
`PROVISIONING_FAILED`. There is no distributed transaction across DDL and DML, so compensation is
the honest design.

**Cross-schema work** (`service/RecruiterService.create`): account + membership in `public` first,
then `team_members` in the company schema; if the second step fails the new account is removed
again.

### 2.7 Flyway instead of `hbm2ddl.auto`

- Migrations: `db/controlplane/V1__control_plane.sql` (public) and `db/tenant/V1__company_schema.sql` (every company schema). One baseline file each (D-116); every later change is a new `V2__…` file.
- Flyway records each applied file with a checksum in `flyway_schema_history` (one table per schema). **An applied file is never edited**, not even a comment: Flyway refuses to start. Changes go in a new `V<n>__…sql`. `MigrationChecksumTest` fails the build first (pinned checksums).
- Hibernate never creates or alters tables (`hbm2ddl.auto = none`), so database rules such as `CHECK`, unique indexes on `lower(email)`, the append-only audit trigger and GIN indexes are written explicitly and reviewed.

### 2.8 Turning database errors into HTTP answers

A unique index violation (two people saving the same email at the same moment) reaches the service
as a Hibernate `ConstraintViolationException`. `service/ConstraintViolations` maps the index name
(`ux_candidates_email_lower`, `ux_teams_name_lower`, …) to a field and returns 409 with
`{"fields": {"email": "..."}}`. The services also pre-check (`emailTaken`) for a friendly message;
the index covers the race.

---

## 3. Ember in this project

### 3.1 The concepts, mapped to files

| Ember concept | What it is | Here |
|---|---|---|
| **Router** | URL → route name tree. | `app/router.js`: `login`, `signup`, and `authenticated` (path `''`) with `dashboard`, `candidates/{index,new,:candidate_id}`, `settings/{recruiters,teams,jobs,password}`, `change-password`. |
| **Route** | Runs before a page renders: `beforeModel` (guards/redirects), `model` (data). | `routes/authenticated.js` is the guard for everything signed-in; `routes/authenticated/home.js` and `settings/index.js` only redirect. |
| **Template** (`.gjs`) | The page for a route. Strict mode: everything used is imported. | `templates/authenticated/candidates/index.gjs` renders `<CandidateSearch />`. |
| **Component** | Reusable UI with its own state (`@tracked`) and actions. Arguments arrive as `@name`. | `candidate-form.gjs`, `candidate-search.gjs`, `recruiters-settings.gjs`, … |
| **Service** | App-wide singleton, injected with `@service`. | `services/api.js` (HTTP), `services/session.js` (who is logged in). |
| **Tracked state** | `@tracked x`: assigning a new value re-renders what reads it. Assign new arrays/objects (`this.ids = [...this.ids, id]`), do not mutate. | All form fields and lists. |
| **Helpers** | Plain functions called in templates: `{{statusLabel a.status}}`. | `utils/format.js` (`eq`, `includes`, `formatDate`, `statusLabel`). |

No ember-data: the API is small, and plain `fetch` through one service is easier to explain and debug.

### 3.2 Build and serve

- **HTTPS**: Tomcat serves the app on https://localhost:8443 (connector in `deployment/tomcat/conf/server.xml`, PEM key and self-signed certificate from `scripts/create-certificate.sh`). `web.xml` has a `CONFIDENTIAL` security-constraint, so http://localhost:8080 only redirects, and `JSESSIONID` is `Secure; HttpOnly; SameSite=Lax`.

- **Development**: `npm start` (Vite on :4200). `vite.config.mjs` proxies `/api` to Tomcat on https://localhost:8443 (self-signed, so `secure: false`), so the browser sees one origin: cookies, CSRF and no CORS, exactly like production.
- **Production**: `scripts/deploy.sh` runs `npm run build` (→ `frontend/dist/`), then Maven packs `dist/` into the WAR (profile `with-frontend` in `pom.xml`) and deploys it as Tomcat's `ROOT.war`.
- **Deep links**: `/candidates/123` does not exist on the server. `routing/SpaFallbackFilter` forwards any non-`/api`, non-file path to `index.html`, and the Ember router takes over.

### 3.3 Session and guards: the order of events

1. **Boot** (`routes/application.js`): `session.validate()` → `GET /api/auth/me`. 200 fills `user`, `activeTenant` (company + role), `csrfToken`; 401 just clears. It also starts the "tab visible again" re-check.
2. **Every signed-in page** (`routes/authenticated.js → beforeModel`):
   1. `validate()` again: no valid server session → `/login`.
   2. `mustChangePassword` → only `/change-password` is allowed (no side tabs).
   3. `canOpen(role, target)` from `utils/access.js`: a recruiter going to an HR-only page is sent to `homeRouteFor(role)`.
3. **Any 401 from any call** (`services/api.js`): clear the session and go to `/login`, except for the login call itself and `/api/auth/me` (whose callers decide). This is the fix for the "fresh /signup tab jumps to /login" bug (R-008).

The UI guards are convenience only. **The server is the real gate**: `security.xml` + filters +
row-level checks in services. Saying this unprompted scores well.

### 3.4 A component, line by line: `candidate-form.gjs`

- `constructor`: copies `@candidate` into tracked fields when editing; calls `loadOptions()` (teams + open jobs; the server already limits them to the recruiter's teams).
- `get jobChoices()`: a *getter* derived from tracked state (open jobs of the chosen team + jobs already linked); re-computed automatically when `teamId` changes.
- `update = (field) => (event) => { this[field] = event.target.value; }`: one handler factory for all inputs; in the template `{{on "input" (this.update "email")}}`.
- `submit`: client validation → `api.post`/`api.put` → success message, or `e.fields` → messages under the inputs.
- `{{#if this.session.isHr}}` around "+ New team" / "+ New job": recruiters only create candidates (D-114).

---

## 4. Where Ember and Java meet: the contract

| Topic | Rule |
|---|---|
| Success body | `{"data": ...}` (`ApiResponse.ok/created`); 204 for delete. |
| Error body | `{"error": {"code", "message", "fields", "requestId"}}` (`ErrorBody`); the UI wraps it as `ApiError` (`utils/api-error.js`). |
| Session | Tomcat `JSESSIONID` cookie: HttpOnly, SameSite=Lax, id rotated on login and password change. JavaScript never reads it. |
| CSRF | Token returned by login/sign-up/me; sent back as `X-CSRF-Token` on POST/PUT/DELETE. |
| Company | Never sent by the client. Comes from the session (`ACTIVE_TENANT_ID`). |
| Roles | `ADMIN` = HR, `RECRUITER` = recruiter; endpoint rules in `security.xml`, row rules in services. |

| UI page | Calls |
|---|---|
| Sign-up / login / logout | `POST /api/auth/signup`, `/login`, `/logout`; `GET /api/auth/me` |
| Change password | `POST /api/auth/change-password` |
| Candidates list | `GET /api/candidates?...`, `GET /api/teams`, `GET /api/jobs`, `DELETE /api/candidates/{id}` (HR) |
| Add / edit candidate | `POST /api/candidates`, `GET/PUT /api/candidates/{id}`, `POST /api/teams` + `POST /api/jobs` (HR) |
| Application status | `PUT /api/candidates/{id}/jobs/{jobId}/status` (HR) |
| Settings | `GET/POST /api/org/members`, `PUT /api/org/members/{userId}/teams`, `GET/POST /api/teams`, `GET/POST /api/jobs`, `PUT /api/jobs/{id}/status` |

**Adding an endpoint touches four places**, and `RouteSecurityConsistencyTest` checks the first two
agree: `camel-routes.xml` (route id), `security.xml` (access + roles), the controller's
`registerTo` (same id), and the service.

---

## 5. Debugging playbook

### 5.1 Tools and commands

```bash
cd ~/Documents/interview/candidatelite/development-files
./scripts/tomcat.sh status | log          # is it running? follow catalina.out
./scripts/deploy.sh                       # rebuild UI + WAR, redeploy (--no-ui to skip the UI)
grep "req=<request id>" ../apache-tomcat-10.1.63/logs/catalina.out   # every log line of one request
cd backend && ./mvnw test                 # unit tests (no server needed)
./mvnw verify -Pit                        # + integration tests against the running Tomcat
psql -h localhost -U candidatelite_app -d candidatelite   # password: conf/candidatelite.properties
```

Useful SQL:

```sql
SELECT o.organization_name, t.schema_name, t.status, t.schema_version
FROM organizations o JOIN tenant_schema_registry t ON t.tenant_id = o.id;        -- which schema is whose
SET search_path TO db<id>;  SELECT * FROM candidates;                                -- look inside one company
SELECT version, description, success FROM db<id>.flyway_schema_history;            -- migration state
SELECT created_at, action, outcome, details FROM audit_logs ORDER BY id DESC LIMIT 20;
```

To see Hibernate's SQL temporarily: set `hibernate.show_sql` to `true` in the `.cfg.xml`, redeploy,
and read `catalina.out` (turn it off again).

In the browser: DevTools → Network → the failing `/api/...` call → Response shows `code` and
`requestId` → grep that id in the log. Console shows JavaScript errors.

### 5.2 Symptom → cause → where to look

| Symptom | Most likely cause | Look at |
|---|---|---|
| **HTML** "HTTP Status 404" from `/api/...` | Rule exists in `security.xml` but no Camel route (filters passed, Camel did not match). This happened once (R-007). | `camel-routes.xml`; run `RouteSecurityConsistencyTest`. |
| JSON 404 `NOT_FOUND` "Resource not found" | No `security.xml` rule for that path (deny by default). | `security.xml`. |
| JSON 404 "Unknown operation" | Route id has no controller registration. | `registerTo` in the controller, `AppBootstrapListener`. |
| JSON 404 "Candidate not found" for a recruiter | Row-level rule: candidate is in another team (by design). | `CandidateService.loadVisible`, `team_members`. |
| 405 `METHOD_NOT_ALLOWED` | Path has a rule, but not for this method. | `security.xml`. |
| 401 everywhere after it worked | Session expired (30 min), Tomcat restarted (sessions are not persisted), or account not ACTIVE. | Log in again; `users.status`. |
| 403 `CSRF_TOKEN_INVALID` | Missing/old `X-CSRF-Token` (e.g. curl without it, or a stale tab). | `services/api.js`, response of `/api/auth/me`. |
| 403 `PASSWORD_CHANGE_REQUIRED` | Recruiter still on the temporary password. | `users.must_change_password`. |
| 403 `FORBIDDEN` | Role not in the rule's `roles`. | `security.xml`; audit row `ACCESS_DENIED`. |
| 403 `TENANT_ACCESS_DENIED` | Membership removed, or company schema not registered (startup failed for it). | `user_organizations`; startup log "Registered N of M". |
| 400 `VALIDATION_FAILED` + `fields` | Input rules. | `InputValidator`, the controller. |
| 400 `MALFORMED_REQUEST` | Bad JSON or an unknown field name (strict Jackson). | Request body vs the `…Request` record. |
| 409 `CONFLICT` | Duplicate (email, username, team name, job title). | `ConstraintViolations`, unique indexes in migrations. |
| 500 `INTERNAL_ERROR` | A bug. The body has `requestId`. | `grep req=<id>` → stack trace. |
| Tomcat starts but the app does not ("CandidateLite failed to start") | Flyway `Validate failed` (an applied migration was edited), DB down, wrong password. | First `ERROR` in `catalina.out`; `MigrationChecksumTest`. |
| `LazyInitializationException` | A LAZY association used after the session closed. | Add `join fetch` in the DAO, or build the view inside the transaction. |
| Data appears in the wrong company / `relation does not exist` | search_path not set as expected. | `TenantConnectionProvider`; `TenantSchemaRoutingIT`. |
| UI shows old behaviour | Old WAR or browser cache. | `./scripts/deploy.sh` (builds the UI), hard refresh. |
| UI page blank | JavaScript error. | Browser console; `npm run lint`. |
| Opening a URL directly sends you to `/login` | No valid session (correct), or a guard bug. | `routes/authenticated.js`, Network tab for `/api/auth/me`. |

### 5.3 A debugging story you can tell

"While building the recruitment core, the integration tests failed with a JSON parse error: the
client got HTML. I reproduced it with curl and saw Tomcat's 404 page with security headers set, so
the filters had passed. That meant `security.xml` had the rule but Camel had no route: I had added
the change-password rule and controller but not the route. I fixed it and added
`RouteSecurityConsistencyTest`, checked it fails when the route is removed, so the mistake cannot
come back."

---

## 6. Questions you should be ready for

1. **Why two SessionFactories?** The control plane (users, companies, audit) must be readable before any company is known (login), and must never switch schemas. The tenant factory only ever runs inside one company's schema. Separate pools also stop heavy tenant traffic from starving logins.
2. **How does Hibernate know which schema to use?** The tenant id passed to `withOptions().tenantIdentifier(...)` reaches `TenantConnectionProvider.getConnection(id)`, which looks up the verified schema and calls `setSchema`. The id comes from the session via `TenantContext`, never from the client.
3. **What stops company A from reading company B?** The company id is server-side (session); each connection's search_path contains only that company's schema (not even `public`); unknown ids fail closed; schema names come from UUIDs; ownership is verified through `tenant_metadata`; integration tests cover cross-company access.
4. **Schema-per-tenant vs database-per-tenant vs a `tenant_id` column?** Column: cheapest, but one missing `WHERE` leaks data. Database: strongest isolation, but connections and operations grow per customer. Schema: good isolation with one database and one pool; migrations run per schema (slower with thousands of tenants).
5. **Why Flyway and not `hbm2ddl.auto=update`?** `update` only adds; it cannot rename, change types, move data or drop, and nobody reviews what it does at startup. Flyway gives versioned, reviewed SQL, per-schema history, and protects applied files with checksums.
6. **What is dirty checking? Where do you rely on it?** See 2.1: `JobService.setStatus`, `User.recordFailedLogin`.
7. **N+1, and how you avoid it.** `join fetch` in `CandidateDao.search` and `findDetailed`; one `IN` query for creator names per page.
8. **`LazyInitializationException`?** Using an unloaded lazy association after the session closed; avoided by fetching what the view needs or building the view inside the transaction.
9. **Why are ids UUIDs assigned in Java?** No round-trip for a sequence, ids are usable before insert (composite keys), safe to expose, and the company id gives the schema name.
10. **How is search safe from SQL injection?** Only fixed HQL fragments are concatenated; every value is a bind parameter (`CandidateQueryTest.userInputNeverBecomesPartOfTheQueryText`).
11. **How would you scale search?** `pg_trgm` GIN indexes for "contains", keyset pagination instead of offset, and eventually a search index (OpenSearch) fed from the database.
12. **Why no ember-data?** About twenty endpoints with simple JSON and no shared client-side cache needs; one `api` service is smaller and transparent.
13. **How does the UI know the user's role?** `GET /api/auth/me` returns `activeTenant.role`; the server still checks every call.
14. **What is `@tracked` and why assign new arrays?** Autotracking re-renders readers when a tracked property is *assigned*; mutating an array in place is not an assignment.
15. **How does a deep link like `/candidates/42` work on Tomcat?** `SpaFallbackFilter` forwards non-API paths to `index.html`; the Ember router resolves the URL.
16. **How is CSRF handled?** Session-bound token, sent in a custom header on state-changing calls; plus SameSite=Lax cookies.
17. **What happens if provisioning fails halfway through sign-up?** Compensation: drop the schema, delete the rows, return 500; audit records the failure.
18. **Why keep `AuditAction.TENANT_SELECT` after removing tenant switching?** Audit rows are append-only and some contain it; Hibernate maps the column to the enum and would fail to read those rows.
19. **Where did you disagree with or correct the AI?** See `decisions-log.md` section 4 (R-001 to R-008): e.g. editing applied migrations (R-006), the missing route (R-007).

---

## 7. Practice: do these before the interview

1. **Trace a request.** Log in as a recruiter, add a candidate, copy the `X-Request-Id` from DevTools, `grep req=<id>` in `catalina.out`, and name every class from section 1 that handled it.
2. **Add a field end to end** (e.g. `linkedin_url` on candidates):
   new `db/tenant/V2__candidate_linkedin.sql` (`ALTER TABLE candidates ADD COLUMN linkedin_url VARCHAR(200)`) → pin it in `MigrationChecksumTest` → field + `apply(...)` in `Candidate` → `CandidateRequest`/`CandidateInput` + validation in `CandidateController` → `CandidateViews.Detail` → input in `candidate-form.gjs` → deploy → see Flyway upgrade every company schema in the log.
3. **Watch the SQL.** Turn on `hibernate.show_sql` in `hibernate-tenant.cfg.xml`, open the candidate list, count the queries (expect: search + count + one names query).
4. **Break things on purpose** (then undo):
   - remove a route from `camel-routes.xml` → `./mvnw test` fails in `RouteSecurityConsistencyTest`;
   - change one character in an applied migration → `MigrationChecksumTest` fails;
   - remove `join fetch` from `CandidateDao.findDetailed` → `LazyInitializationException` (500) on the detail page; find it via the request id;
   - call `curl --cacert ../apache-tomcat-10.1.63/conf/ssl/candidatelite.crt -X POST https://localhost:8443/api/teams` without a session → 401; with a session but no CSRF header → 403.
5. **Explain the guard order** in `routes/authenticated.js` and why the server still re-checks everything.
