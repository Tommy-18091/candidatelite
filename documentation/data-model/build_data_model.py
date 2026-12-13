#!/usr/bin/env python3
"""Writes data-model.html (source of CandidateLite-Data-Model.pdf) next to this file.

The schema here mirrors the two Flyway migrations:
  backend/src/main/resources/db/controlplane/V1__control_plane.sql   (schema public)
  backend/src/main/resources/db/tenant/V1__company_schema.sql        (schema db<company id>)
Run scripts/build-data-model.sh to regenerate the PDF after a schema change.
"""
import html
from pathlib import Path

OUT = Path(__file__).with_name("data-model.html")

# ----------------------------------------------------------------------------------------------
# Tables: (column, type, constraints, note). Keys: PK, FK, PK FK, "id->" = logical reference.
# ----------------------------------------------------------------------------------------------
CONTROL = {
    "users": ("People who can sign in: HR and recruiters (candidates never sign in).", [
        ("id", "UUID", "PK, default gen_random_uuid()", ""),
        ("username", "VARCHAR(50)", "NOT NULL, CHECK ^[A-Za-z0-9._-]{3,50}$, unique (case-insensitive)", "shown in the UI"),
        ("email", "VARCHAR(254)", "NOT NULL, unique (case-insensitive)", "the sign-in id; one email = one account"),
        ("full_name", "VARCHAR(100)", "NOT NULL", ""),
        ("password_hash", "VARCHAR(100)", "NOT NULL", "BCrypt"),
        ("status", "VARCHAR(16)", "NOT NULL, ACTIVE | INACTIVE | LOCKED", ""),
        ("must_change_password", "BOOLEAN", "NOT NULL, default false", "recruiter's temporary password"),
        ("failed_login_attempts", "INT", "NOT NULL, default 0, >= 0", "lockout counter"),
        ("locked_until", "TIMESTAMPTZ", "", "temporary lockout"),
        ("last_login_at", "TIMESTAMPTZ", "", ""),
        ("created_at, updated_at", "TIMESTAMPTZ", "NOT NULL", "updated_at kept by trigger"),
    ]),
    "organizations": ("Companies (tenants). Names are not unique: two customers may share a name.", [
        ("id", "UUID", "PK", "also names the company schema"),
        ("organization_name", "VARCHAR(100)", "NOT NULL, indexed lower()", ""),
        ("status", "VARCHAR(16)", "NOT NULL, PROVISIONING | ACTIVE | SUSPENDED | FAILED", ""),
        ("created_by", "UUID", "FK users(id)", "the HR who signed up"),
        ("created_at, updated_at", "TIMESTAMPTZ", "NOT NULL", ""),
    ]),
    "user_organizations": ("Membership with a role: who belongs to which company.", [
        ("user_id", "UUID", "PK, FK users(id) ON DELETE CASCADE", ""),
        ("organization_id", "UUID", "PK, FK organizations(id) ON DELETE CASCADE", ""),
        ("role", "VARCHAR(16)", "NOT NULL, ADMIN | RECRUITER", "ADMIN = HR"),
        ("membership_status", "VARCHAR(16)", "NOT NULL, ACTIVE | INVITED | SUSPENDED", ""),
        ("added_by", "UUID", "FK users(id)", "HR who added the recruiter"),
        ("created_at, updated_at", "TIMESTAMPTZ", "NOT NULL", ""),
    ]),
    "tenant_schema_registry": ("Where each company's data lives.", [
        ("tenant_id", "UUID", "PK, FK organizations(id) ON DELETE CASCADE", "one row per company"),
        ("schema_name", "VARCHAR(63)", "NOT NULL, UNIQUE, CHECK = 'db' || id without hyphens", "never from user input"),
        ("connection_config_ref", "VARCHAR(50)", "NOT NULL, default 'default'", "key into server config, no secret"),
        ("schema_version", "VARCHAR(20)", "", "Flyway version of that schema"),
        ("status", "VARCHAR(16)", "NOT NULL, PROVISIONING | ACTIVE | SUSPENDED | FAILED", ""),
        ("created_at, updated_at", "TIMESTAMPTZ", "NOT NULL", ""),
    ]),
    "audit_logs": ("Accounting: append-only (a trigger rejects UPDATE and DELETE).", [
        ("id", "BIGINT", "PK, identity", ""),
        ("user_id", "UUID", "FK users(id)", "who (null before login)"),
        ("tenant_id", "UUID", "FK organizations(id)", "in which company"),
        ("action", "VARCHAR(40)", "NOT NULL", "e.g. LOGIN_SUCCESS, CANDIDATE_CREATE"),
        ("resource_type, resource_id", "VARCHAR(40), VARCHAR(64)", "", "what was touched"),
        ("outcome", "VARCHAR(16)", "NOT NULL, SUCCESS | DENIED | FAILURE", ""),
        ("ip_address, user_agent, request_id", "INET, VARCHAR(255), VARCHAR(36)", "", "request context"),
        ("details", "JSONB", "", "extra facts, never passwords"),
        ("created_at", "TIMESTAMPTZ", "NOT NULL", "indexed with tenant_id and with user_id"),
    ]),
}

COMPANY = {
    "tenant_metadata": ("Exactly one row: the id of the company that owns this schema.", [
        ("tenant_id", "UUID", "PK, singleton unique index", "checked against the registry before use"),
        ("created_at", "TIMESTAMPTZ", "NOT NULL", ""),
    ]),
    "teams": ("Created by HR. Recruiters work only inside their teams.", [
        ("id", "UUID", "PK", ""),
        ("name", "VARCHAR(60)", "NOT NULL, unique (case-insensitive)", ""),
        ("created_by", "UUID", "NOT NULL", "public.users id"),
        ("created_at", "TIMESTAMPTZ", "NOT NULL", ""),
    ]),
    "team_members": ("Which recruiter is in which team (a recruiter has at least one team).", [
        ("team_id", "UUID", "PK, FK teams(id) ON DELETE CASCADE", ""),
        ("user_id", "UUID", "PK", "public.users id (recruiter)"),
        ("added_by", "UUID", "NOT NULL", "public.users id (HR)"),
        ("created_at", "TIMESTAMPTZ", "NOT NULL", ""),
    ]),
    "jobs": ("Openings of a team; HR creates, opens and closes them.", [
        ("id", "UUID", "PK", ""),
        ("title", "VARCHAR(100)", "NOT NULL, unique per team (case-insensitive)", ""),
        ("team_id", "UUID", "NOT NULL, FK teams(id)", ""),
        ("status", "VARCHAR(10)", "NOT NULL, OPEN | CLOSED", "only OPEN jobs take new applications"),
        ("created_by", "UUID", "NOT NULL", "public.users id"),
        ("created_at, updated_at", "TIMESTAMPTZ", "NOT NULL", ""),
    ]),
    "candidates": ("Candidate records (no login). Each applies for at least one job (checked by the API).", [
        ("id", "UUID", "PK", ""),
        ("first_name, last_name", "VARCHAR(60)", "NOT NULL", ""),
        ("email", "VARCHAR(254)", "NOT NULL, unique (case-insensitive)", ""),
        ("phone", "VARCHAR(20)", "", ""),
        ("years_of_experience", "SMALLINT", "NOT NULL, 0 to 60, indexed", ""),
        ("skills", "TEXT[]", "NOT NULL, default '{}', GIN index", "stored lower-case"),
        ("current_company, location", "VARCHAR(100)", "", ""),
        ("notes", "VARCHAR(2000)", "", ""),
        ("team_id", "UUID", "NOT NULL, FK teams(id), indexed", "decides who can see the candidate"),
        ("created_by", "UUID", "NOT NULL", "public.users id"),
        ("created_at, updated_at", "TIMESTAMPTZ", "NOT NULL", "created_at indexed (newest first)"),
    ]),
    "candidate_jobs": ("Applications: a candidate linked to a job, with a status only HR changes.", [
        ("candidate_id", "UUID", "PK, FK candidates(id) ON DELETE CASCADE", ""),
        ("job_id", "UUID", "PK, FK jobs(id), indexed with status", ""),
        ("status", "VARCHAR(24)", "NOT NULL, APPLIED | INTERVIEW_IN_PROGRESS | SELECTED | REJECTED", ""),
        ("created_by", "UUID", "NOT NULL", "public.users id"),
        ("created_at, updated_at", "TIMESTAMPTZ", "NOT NULL", ""),
    ]),
}

# ----------------------------------------------------------------------------------------------
# Diagram drawing (SVG). Boxes list a short form of the columns; full detail is in the tables.
# ----------------------------------------------------------------------------------------------
HEAD, ROW, W = 30, 21, 270
INK, LINE, PK_BG, MUTED = "#12213f", "#2357d6", "#e8efff", "#6a7486"


class Box:
    def __init__(self, name, x, y, rows, ghost=False, w=W):
        self.name, self.x, self.y, self.rows, self.ghost, self.w = name, x, y, rows, ghost, w
        self.h = HEAD + ROW * len(rows) + 6

    def row_y(self, i):
        return self.y + HEAD + ROW * i + ROW / 2 + 3

    def svg(self):
        dash = ' stroke-dasharray="6 4"' if self.ghost else ""
        fill = "#f6f7f9" if self.ghost else "#ffffff"
        head = "#8a94a6" if self.ghost else INK
        out = [f'<rect x="{self.x}" y="{self.y}" width="{self.w}" height="{self.h}" rx="6" fill="{fill}" '
               f'stroke="{head}" stroke-width="1.4"{dash}/>',
               f'<path d="M{self.x} {self.y + 6} a6 6 0 0 1 6 -6 h{self.w - 12} a6 6 0 0 1 6 6 v{HEAD - 6} '
               f'h-{self.w} z" fill="{head}"/>',
               f'<text x="{self.x + 12}" y="{self.y + 20}" class="bt">{html.escape(self.name)}</text>']
        for i, (key, text) in enumerate(self.rows):
            y = self.row_y(i)
            if key:
                out.append(f'<rect x="{self.x + 8}" y="{y - 8}" width="{len(key) * 7 + 8}" height="15" rx="3" '
                           f'fill="{PK_BG}"/>')
                out.append(f'<text x="{self.x + 12}" y="{y + 3.5}" class="key">{key}</text>')
            tx = self.x + (len(key) * 7 + 22 if key else 12)
            out.append(f'<text x="{tx}" y="{y + 4}" class="col">{html.escape(text)}</text>')
        return "\n".join(out)


def end_mark(p, q, kind):
    """Crow's-foot notation at point p, line arriving from q. kind: 'one' or 'many'."""
    (px, py), (qx, qy) = p, q
    dx, dy = (px > qx) - (px < qx), (py > qy) - (py < qy)   # unit direction towards p
    nx, ny = -dy, dx                                         # perpendicular
    if kind == "many":
        bx, by = px - dx * 14, py - dy * 14
        foot = " ".join(f"M{bx} {by} L{px + nx * s * 8} {py + ny * s * 8}" for s in (-1, 0, 1))
        bar_x, bar_y = px - dx * 20, py - dy * 20
    else:
        foot = ""
        bar_x, bar_y = px - dx * 10, py - dy * 10
    bar = f"M{bar_x + nx * 8} {bar_y + ny * 8} L{bar_x - nx * 8} {bar_y - ny * 8}"
    return f'<path d="{foot} {bar}" stroke="{LINE}" stroke-width="1.6" fill="none"/>'


def rel(points, a="one", b="many", label=None, label_at=None, dashed=False, color=LINE):
    pts = " ".join(f"{x},{y}" for x, y in points)
    dash = ' stroke-dasharray="5 4"' if dashed else ""
    out = [f'<polyline points="{pts}" fill="none" stroke="{color}" stroke-width="1.6"{dash}/>']
    if a:
        out.append(end_mark(points[0], points[1], a))
    if b:
        out.append(end_mark(points[-1], points[-2], b))
    if label:
        lx, ly = label_at
        out.append(f'<text x="{lx}" y="{ly}" class="rl">{html.escape(label)}</text>')
    return "\n".join(out)


STYLE = (f"<style>.bt{{font:600 14px DejaVu Sans,Arial;fill:#fff}}"
         f".col{{font:12px DejaVu Sans,Arial;fill:{INK}}}"
         f".key{{font:700 10px DejaVu Sans Mono,monospace;fill:{LINE}}}"
         f".rl{{font:italic 11px DejaVu Sans,Arial;fill:{MUTED}}}</style>")


def svg(width, height, parts):
    return (f'<svg viewBox="0 0 {width} {height}" xmlns="http://www.w3.org/2000/svg" class="diagram">'
            f'{STYLE}{"".join(parts)}</svg>')


def control_plane_diagram():
    users = Box("users", 20, 40, [("PK", "id"), ("", "username  (unique, any case)"),
                                  ("", "email  (unique, any case)"), ("", "full_name"),
                                  ("", "password_hash  (BCrypt)"), ("", "status"),
                                  ("", "must_change_password"), ("", "failed_login_attempts"),
                                  ("", "locked_until, last_login_at")])
    uo = Box("user_organizations", 385, 40, [("PK FK", "user_id"), ("PK FK", "organization_id"),
                                             ("", "role  ADMIN (HR) | RECRUITER"),
                                             ("", "membership_status"), ("FK", "added_by → users")])
    org = Box("organizations", 750, 40, [("PK", "id"), ("", "organization_name"), ("", "status"),
                                         ("FK", "created_by → users")])
    reg = Box("tenant_schema_registry", 750, 245, [("PK FK", "tenant_id"),
                                                   ("", "schema_name = 'db' + id"),
                                                   ("", "connection_config_ref"), ("", "schema_version"),
                                                   ("", "status")])
    audit = Box("audit_logs  (append-only)", 385, 245, [("PK", "id  (identity)"), ("FK", "user_id"),
                                                        ("FK", "tenant_id"), ("", "action, outcome"),
                                                        ("", "resource_type, resource_id"),
                                                        ("", "ip_address, request_id"), ("", "details  (JSONB)")])
    parts = [b.svg() for b in (users, uo, org, reg, audit)]
    y_u = users.row_y(0)
    parts.append(rel([(users.x + W, y_u), (uo.x, uo.row_y(0))], "one", "many"))
    parts.append(rel([(org.x, org.row_y(0)), (720, org.row_y(0)), (720, uo.row_y(1)),
                      (uo.x + W, uo.row_y(1))], "one", "many"))
    parts.append(rel([(org.x + W / 2, org.y + org.h), (reg.x + W / 2, reg.y)], "one", "one"))
    parts.append(rel([(users.x + W / 2, users.y + users.h), (users.x + W / 2, audit.row_y(1)),
                      (audit.x, audit.row_y(1))], "one", "many", dashed=True))
    parts.append(rel([(org.x + 40, org.y + org.h), (org.x + 40, 215), (audit.x + W - 40, 215),
                      (audit.x + W - 40, audit.y)], "one", "many", dashed=True))
    parts.append(rel([(org.x + W / 2, org.y), (org.x + W / 2, 14), (users.x + W / 2, 14),
                      (users.x + W / 2, users.y)], "many", "one", label="organizations.created_by",
                     label_at=(430, 10), dashed=True, color="#8a94a6"))
    return svg(1040, 440, parts)


def company_diagram():
    tm = Box("team_members", 20, 40, [("PK FK", "team_id"), ("PK", "user_id  (recruiter)"), ("", "added_by")])
    teams = Box("teams", 385, 40, [("PK", "id"), ("", "name  (unique, any case)"), ("", "created_by")])
    jobs = Box("jobs", 750, 40, [("PK", "id"), ("FK", "team_id"), ("", "title  (unique per team)"),
                                 ("", "status  OPEN | CLOSED"), ("", "created_by")])
    cand = Box("candidates", 385, 215, [("PK", "id"), ("", "first_name, last_name"), ("", "email  (unique)"),
                                        ("", "phone, location, current_company"),
                                        ("", "years_of_experience  0..60"), ("", "skills  TEXT[] (GIN)"),
                                        ("", "notes"), ("FK", "team_id"), ("", "created_by")])
    cj = Box("candidate_jobs  (applications)", 750, 285, [("PK FK", "candidate_id"), ("PK FK", "job_id"),
                                                          ("", "status  APPLIED |"),
                                                          ("", "  INTERVIEW_IN_PROGRESS |"),
                                                          ("", "  SELECTED | REJECTED"),
                                                          ("", "created_by")])
    meta = Box("tenant_metadata", 20, 380, [("PK", "tenant_id  (exactly one row)")])
    ghost = Box("public.users  (other schema)", 20, 215, [("", "referenced by id, no FK:"),
                                                          ("", "team_members.user_id, added_by,"),
                                                          ("", "every created_by column")], ghost=True)
    parts = [b.svg() for b in (tm, teams, jobs, cand, cj, meta, ghost)]
    parts.append(rel([(teams.x, teams.row_y(0)), (tm.x + W, tm.row_y(0))], "one", "many"))
    parts.append(rel([(teams.x + W, teams.row_y(0)), (712, teams.row_y(0)), (712, jobs.row_y(1)),
                      (jobs.x, jobs.row_y(1))], "one", "many"))
    parts.append(rel([(teams.x + W / 2, teams.y + teams.h), (cand.x + W / 2, cand.y)], "one", "many"))
    parts.append(rel([(cand.x + W, cand.row_y(0)), (705, cand.row_y(0)), (705, cj.row_y(0)),
                      (cj.x, cj.row_y(0))], "one", "many", label="cascade", label_at=(712, 268)))
    parts.append(rel([(jobs.x + W / 2, jobs.y + jobs.h), (cj.x + W / 2, cj.y)], "one", "many"))
    parts.append(rel([(tm.x + 60, tm.y + tm.h), (tm.x + 60, ghost.y)], None, None, dashed=True, color="#8a94a6"))
    return svg(1040, 470, parts)


def layout_diagram():
    """Database → schemas overview."""
    p = ['<rect x="10" y="10" width="1020" height="190" rx="10" fill="#f4f6fa" stroke="#c9d0db"/>',
         '<text x="28" y="38" class="bt" style="fill:#12213f">PostgreSQL database  candidatelite</text>']
    boxes = [(30, "public", ["users · organizations · user_organizations", "tenant_schema_registry · audit_logs",
                             "flyway_schema_history"], "control plane (shared)"),
             (380, "db4ae6ac…", ["tenant_metadata · teams · team_members",
                                                         "jobs · candidates · candidate_jobs",
                                                         "flyway_schema_history"], "company A"),
             (730, "db7f3c…  (one per company)", ["same tables, same migration,", "own data only",
                                                 ""], "company B, C, …")]
    for x, name, lines, tag in boxes:
        p.append(f'<rect x="{x}" y="56" width="280" height="128" rx="8" fill="#fff" stroke="{INK}" stroke-width="1.3"/>')
        p.append(f'<text x="{x + 14}" y="80" class="col" style="font-weight:700">schema {html.escape(name)}</text>')
        for i, line in enumerate(lines):
            p.append(f'<text x="{x + 14}" y="{106 + i * 20}" class="col">{html.escape(line)}</text>')
        p.append(f'<text x="{x + 14}" y="172" class="rl">{html.escape(tag)}</text>')
    return svg(1040, 210, p)


# ----------------------------------------------------------------------------------------------
def table_html(name, spec):
    desc, cols = spec
    rows = "".join(f"<tr><td><code>{html.escape(c)}</code></td><td>{html.escape(t)}</td>"
                   f"<td>{html.escape(k)}</td><td>{html.escape(n)}</td></tr>" for c, t, k, n in cols)
    return (f'<div class="tbl"><h3><code>{name}</code></h3><p class="muted">{html.escape(desc)}</p>'
            f"<table><tr><th>Column</th><th>Type</th><th>Constraints</th><th>Note</th></tr>{rows}</table></div>")


PAGE = """<!DOCTYPE html>
<html lang="en"><head><meta charset="utf-8"><title>CandidateLite: data model</title>
<!-- Generated by build_data_model.py. Do not edit by hand. -->
<style>
 @page {{ size: A4; margin: 15mm 14mm; }}
 body {{ font-family: "DejaVu Sans", Arial, sans-serif; font-size: 9.6pt; line-height: 1.45; color: #1b2433; margin: 0; }}
 h1 {{ font-size: 21pt; margin: 0 0 1mm; color: #12213f; }}
 .subtitle {{ color: #5b6678; font-size: 11pt; margin: 0 0 5mm; }}
 h2 {{ font-size: 13pt; color: #12213f; margin: 6mm 0 2mm; padding-bottom: 1mm; border-bottom: 1px solid #d9dee7; break-after: avoid; }}
 h3 {{ font-size: 10.5pt; margin: 3.5mm 0 0.5mm; break-after: avoid; }}
 p {{ margin: 0 0 2mm; }} ul {{ margin: 0 0 2.5mm; padding-left: 5mm; }} li {{ margin-bottom: 0.8mm; }}
 code {{ font-family: "DejaVu Sans Mono", monospace; font-size: 8.6pt; }}
 p code, li code, td code {{ background: #eef1f6; padding: 0 1mm; border-radius: 2px; }}
 table {{ border-collapse: collapse; width: 100%; margin: 1mm 0 2mm; font-size: 8.6pt; }}
 th, td {{ text-align: left; vertical-align: top; padding: 0.9mm 2mm; border-bottom: 1px solid #e1e5ec; }}
 th {{ font-size: 7.8pt; text-transform: uppercase; letter-spacing: .04em; color: #5b6678; border-bottom: 1.4px solid #c9d0db; }}
 td:first-child {{ width: 26%; }} td:nth-child(2) {{ width: 17%; }}
 .tbl {{ break-inside: avoid; }}
 .muted {{ color: #5b6678; }}
 .diagram {{ width: 100%; height: auto; display: block; margin: 2mm 0 1mm; }}
 .fig {{ break-inside: avoid; }}
 .legend {{ font-size: 8.4pt; color: #5b6678; }}
 .box {{ border: 1px solid #c9d6f2; background: #f3f7ff; border-radius: 5px; padding: 2.5mm 3.5mm; margin: 2mm 0 3mm; break-inside: avoid; }}
 .page-break {{ break-before: page; }}
 ol {{ margin: 0 0 2.5mm; padding-left: 5mm; }}
</style></head><body>

<h1>CandidateLite: data model</h1>
<p class="subtitle">PostgreSQL · one database · a shared control plane plus one schema per company</p>

<p>CandidateLite is multi-tenant: every company (tenant) that signs up gets its own PostgreSQL <b>schema</b> inside a
single database. The shared schema <code>public</code> holds who can sign in, which company they belong to, where
each company's data lives, and the audit log. A company's own data (teams, jobs, candidates, applications) lives
only in its schema, <code>db</code> + the company id. Both schemas are created by Flyway migrations.</p>

<div class="fig">{layout}</div>

<div class="box"><b>Design choices in one line each</b>
<ul>
<li><b>Schema per company, not database per company:</b> one connection pool for all companies, one backup and one
    place to operate, while each company's queries can only address its own tables.</li>
<li><b>Schema name = <code>db</code> + organization id</b> (UUID without hyphens). It is never built from user input, never
    collides and does not change when a company is renamed; a CHECK constraint enforces it.</li>
<li><b>Authentication and roles live in <code>public</code></b>, because they are needed before the company schema is known.</li>
<li><b>UUID keys everywhere</b>; the audit log uses a sequence (identity) because it is append-only and ordered.</li>
</ul></div>

<h2>1. Control plane: schema <code>public</code></h2>
<p>Authentication (<code>users</code>), authorization (<code>user_organizations</code> with the role) and accounting
(<code>audit_logs</code>), the AAA model, plus the registry of company schemas.</p>
<div class="fig">{control}
<p class="legend">Notation: <b>│</b> one, <b>crow's foot</b> many. Solid line: required foreign key. Dashed: optional
foreign key. <b>PK</b> primary key, <b>FK</b> foreign key.</p></div>
<ul>
<li>A user belongs to a company through <code>user_organizations</code>, which carries the role: <code>ADMIN</code> (HR) or
    <code>RECRUITER</code>. One email = one account = one company, and each company has one HR (its creator).</li>
<li><code>tenant_schema_registry</code> is one-to-one with <code>organizations</code> and says which schema holds the
    company's data, its status and its migration version.</li>
<li><code>audit_logs</code> keeps <code>user_id</code> and <code>tenant_id</code> as foreign keys <i>without</i> cascade: people and
    companies with history are deactivated, not deleted. A trigger rejects every UPDATE and DELETE.</li>
</ul>

<h2>2. Company schema: <code>db&lt;company id&gt;</code></h2>
<p>Every company has an identical copy of these tables, created by the same migration when the company signs up.</p>
<div class="fig">{company}</div>
<ul>
<li><b>Teams decide visibility.</b> A recruiter belongs to one or more teams (<code>team_members</code>) and sees only the
    candidates whose <code>team_id</code> is one of them; HR sees all.</li>
<li><b>Applications</b> (<code>candidate_jobs</code>) link a candidate to jobs of the company, each with its own status.
    Deleting a candidate deletes their applications (cascade); jobs are closed, not deleted.</li>
<li><b>References to people</b> (<code>user_id</code>, <code>added_by</code>, <code>created_by</code>) hold <code>public.users.id</code>
    as plain UUIDs. A foreign key cannot point into <code>public</code>, because company connections only see their own schema;
    the application validates these ids.</li>
<li><b><code>tenant_metadata</code></b> stores the owning company's id. Before a schema is used, it is compared with the
    registry, so a wrong registry row cannot send one company's requests into another company's schema.</li>
</ul>

<h2>3. Integrity rules enforced by the database</h2>
<table>
<tr><th>Rule</th><th>How</th></tr>
<tr><td>Unique sign-in ids</td><td>unique indexes on <code>lower(email)</code> and <code>lower(username)</code></td></tr>
<tr><td>Unique names inside a company</td><td><code>lower(teams.name)</code>; <code>(team_id, lower(jobs.title))</code>; <code>lower(candidates.email)</code></td></tr>
<tr><td>Allowed values</td><td>CHECK constraints on every status and role column, username pattern, experience 0–60</td></tr>
<tr><td>Schema name cannot be forged</td><td>CHECK <code>schema_name = 'db' || replace(tenant_id::text, '-', '')</code></td></tr>
<tr><td>One owner per company schema</td><td><code>tenant_metadata</code> has a singleton unique index (exactly one row)</td></tr>
<tr><td>No duplicate memberships or applications</td><td>composite primary keys on <code>user_organizations</code>, <code>team_members</code>, <code>candidate_jobs</code></td></tr>
<tr><td>Audit trail cannot be changed</td><td>trigger <code>trg_audit_logs_immutable</code> raises on UPDATE or DELETE</td></tr>
<tr><td><code>updated_at</code> is always current</td><td>trigger <code>set_updated_at()</code> on control-plane tables</td></tr>
</table>
<p class="muted">Enforced by the application instead: each candidate applies for at least one job, only OPEN jobs take
new applications, recruiters only act inside their teams, only HR changes statuses.</p>

<h2>4. How a request reaches the right schema</h2>
<ol>
<li>After login the session holds the user id, company id and role (read from <code>user_organizations</code>).</li>
<li>For company endpoints the server looks up <code>tenant_schema_registry</code> (status must be ACTIVE).</li>
<li>Hibernate's multi-tenant connection provider takes a pooled connection and sets
    <code>search_path</code> to that one schema (without <code>public</code>); on release it resets it.</li>
<li>Queries use unqualified table names (<code>candidates</code>, <code>jobs</code>, …), so they can only reach that company's tables.</li>
</ol>

<h2>5. What sign-up creates</h2>
<ol>
<li>One transaction in <code>public</code>: <code>users</code> (the HR), <code>organizations</code> and
    <code>tenant_schema_registry</code> (status PROVISIONING), and <code>user_organizations</code> (role ADMIN).</li>
<li><code>CREATE SCHEMA db&lt;id&gt;</code>, then Flyway runs the company migration in it, which also inserts
    <code>tenant_metadata</code>.</li>
<li>The company and its registry row become ACTIVE, and the sign-up is written to <code>audit_logs</code>.
    If any step fails, the schema and rows are removed again and the failure is audited.</li>
</ol>

<h2>6. Table reference</h2>
<h3 style="margin-top:0">Schema <code>public</code></h3>
{control_tables}
<h3>Schema <code>db&lt;company id&gt;</code> (one per company)</h3>
{company_tables}
<p class="muted">Source: <code>backend/src/main/resources/db/controlplane/V1__control_plane.sql</code> and
<code>db/tenant/V1__company_schema.sql</code>. Further changes are new Flyway files (<code>V2__…</code>); applied migrations are
never edited, which a unit test enforces by pinning their checksums.</p>
</body></html>
"""

OUT.write_text(PAGE.format(
    layout=layout_diagram(), control=control_plane_diagram(), company=company_diagram(),
    control_tables="".join(table_html(n, s) for n, s in CONTROL.items()),
    company_tables="".join(table_html(n, s) for n, s in COMPANY.items())))
print(f"Wrote {OUT}")
