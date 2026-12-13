-- =====================================================================================
-- One company's schema (db<company id>). Flyway runs this file once per company, with that
-- schema as the default schema, so the table names below are unqualified.
-- *_by and user_id columns hold public.users.id. Company connections cannot see the public
-- schema, so these are plain UUIDs without a foreign key (D-105).
-- =====================================================================================

-- Which company owns this schema. Checked against the registry before the schema is used,
-- so a wrong registry row can never send one company's traffic into another's schema.
CREATE TABLE tenant_metadata (
    tenant_id  UUID        PRIMARY KEY,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX ux_tenant_metadata_singleton ON tenant_metadata ((true));   -- exactly one row
INSERT INTO tenant_metadata (tenant_id) VALUES ('${tenantId}');

-- ---------- Teams (created by HR, D-114) and their recruiters ----------
CREATE TABLE teams (
    id         UUID        PRIMARY KEY,
    name       VARCHAR(60) NOT NULL,
    created_by UUID        NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX ux_teams_name_lower ON teams (lower(name));

CREATE TABLE team_members (
    team_id    UUID        NOT NULL REFERENCES teams (id) ON DELETE CASCADE,
    user_id    UUID        NOT NULL,                                  -- a recruiter
    added_by   UUID        NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (team_id, user_id)
);
CREATE INDEX ix_team_members_user ON team_members (user_id);

-- ---------- Jobs (created, opened and closed by HR) ----------
CREATE TABLE jobs (
    id         UUID         PRIMARY KEY,
    title      VARCHAR(100) NOT NULL,
    team_id    UUID         NOT NULL REFERENCES teams (id),
    status     VARCHAR(10)  NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'CLOSED')),
    created_by UUID         NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX ux_jobs_team_title_lower ON jobs (team_id, lower(title));

-- ---------- Candidates (records only: candidates never log in, D-100) ----------
CREATE TABLE candidates (
    id                  UUID          PRIMARY KEY,
    first_name          VARCHAR(60)   NOT NULL,
    last_name           VARCHAR(60)   NOT NULL,
    email               VARCHAR(254)  NOT NULL,
    phone               VARCHAR(20),
    years_of_experience SMALLINT      NOT NULL CHECK (years_of_experience BETWEEN 0 AND 60),
    skills              TEXT[]        NOT NULL DEFAULT '{}',          -- lower-case (D-109)
    current_company     VARCHAR(100),
    location            VARCHAR(100),
    notes               VARCHAR(2000),
    team_id             UUID          NOT NULL REFERENCES teams (id),
    created_by          UUID          NOT NULL,
    created_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX ux_candidates_email_lower ON candidates (lower(email));
-- Indexes for the list and its filters (D-110)
CREATE INDEX ix_candidates_team       ON candidates (team_id);
CREATE INDEX ix_candidates_created    ON candidates (created_at DESC);
CREATE INDEX ix_candidates_experience ON candidates (years_of_experience);
CREATE INDEX ix_candidates_skills     ON candidates USING GIN (skills);

-- ---------- Applications: a candidate linked to a job; only HR changes the status ----------
CREATE TABLE candidate_jobs (
    candidate_id UUID        NOT NULL REFERENCES candidates (id) ON DELETE CASCADE,
    job_id       UUID        NOT NULL REFERENCES jobs (id),
    status       VARCHAR(24) NOT NULL DEFAULT 'APPLIED'
                 CHECK (status IN ('APPLIED', 'INTERVIEW_IN_PROGRESS', 'SELECTED', 'REJECTED')),
    created_by   UUID        NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (candidate_id, job_id)
);
CREATE INDEX ix_candidate_jobs_job ON candidate_jobs (job_id, status);
