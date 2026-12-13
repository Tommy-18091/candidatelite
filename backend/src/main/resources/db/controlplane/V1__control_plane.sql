-- =====================================================================================
-- Control plane: schema "public" of database "candidatelite".
-- AAA (Authentication, Authorization, Accounting) and the registry of company schemas.
-- Every company's own data lives in its own schema, see db/tenant/V1__company_schema.sql.
-- Model and reasons: documentation/decisions-log.md, section 3.
-- =====================================================================================

-- Keeps updated_at current on every UPDATE.
CREATE FUNCTION set_updated_at() RETURNS trigger AS $$
BEGIN
    NEW.updated_at := now();
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

-- ---------- Authentication: people who can log in (HR and recruiters) ----------
CREATE TABLE users (
    id                    UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    username              VARCHAR(50)  NOT NULL CHECK (username ~ '^[A-Za-z0-9._-]{3,50}$'),
    email                 VARCHAR(254) NOT NULL,
    full_name             VARCHAR(100) NOT NULL,
    password_hash         VARCHAR(100) NOT NULL,                     -- BCrypt
    status                VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE'
                          CHECK (status IN ('ACTIVE', 'INACTIVE', 'LOCKED')),
    must_change_password  BOOLEAN      NOT NULL DEFAULT false,       -- recruiter's temporary password (D-102)
    failed_login_attempts INT          NOT NULL DEFAULT 0 CHECK (failed_login_attempts >= 0),
    locked_until          TIMESTAMPTZ,                               -- temporary lockout after failed logins
    last_login_at         TIMESTAMPTZ,
    created_at            TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at            TIMESTAMPTZ  NOT NULL DEFAULT now()
);
-- One email = one account (D-103); both unique regardless of case.
CREATE UNIQUE INDEX ux_users_username_lower ON users (lower(username));
CREATE UNIQUE INDEX ux_users_email_lower    ON users (lower(email));
CREATE TRIGGER trg_users_updated_at BEFORE UPDATE ON users
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- ---------- Companies (tenants) ----------
-- Names are not unique: two customers may use the same name (D-098).
CREATE TABLE organizations (
    id                UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_name VARCHAR(100) NOT NULL,
    status            VARCHAR(16)  NOT NULL DEFAULT 'PROVISIONING'
                      CHECK (status IN ('PROVISIONING', 'ACTIVE', 'SUSPENDED', 'FAILED')),
    created_by        UUID         REFERENCES users (id),
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX ix_organizations_name_lower ON organizations (lower(organization_name));
CREATE TRIGGER trg_organizations_updated_at BEFORE UPDATE ON organizations
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- ---------- Authorization: who belongs to which company, with which role ----------
-- ADMIN = HR, RECRUITER = recruiter (D-100). Endpoint permissions are in security.xml.
CREATE TABLE user_organizations (
    user_id           UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    organization_id   UUID        NOT NULL REFERENCES organizations (id) ON DELETE CASCADE,
    role              VARCHAR(16) NOT NULL
                      CONSTRAINT ck_user_organizations_role CHECK (role IN ('ADMIN', 'RECRUITER')),
    membership_status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE'
                      CHECK (membership_status IN ('ACTIVE', 'INVITED', 'SUSPENDED')),
    added_by          UUID        REFERENCES users (id),
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, organization_id)
);
CREATE INDEX ix_user_organizations_org ON user_organizations (organization_id);
CREATE TRIGGER trg_user_organizations_updated_at BEFORE UPDATE ON user_organizations
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- ---------- Registry of company schemas ----------
-- Schema name = 'db' + company id without hyphens (D-098): never derived from user input.
CREATE TABLE tenant_schema_registry (
    tenant_id             UUID        PRIMARY KEY REFERENCES organizations (id) ON DELETE CASCADE,
    schema_name           VARCHAR(63) NOT NULL UNIQUE
                          CONSTRAINT ck_tenant_schema_registry_schema_name
                          CHECK (schema_name = 'db' || replace(tenant_id::text, '-', '')),
    connection_config_ref VARCHAR(50) NOT NULL DEFAULT 'default',  -- key into the server config, never a credential
    schema_version        VARCHAR(20),
    status                VARCHAR(16) NOT NULL DEFAULT 'PROVISIONING'
                          CHECK (status IN ('PROVISIONING', 'ACTIVE', 'SUSPENDED', 'FAILED')),
    created_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at            TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TRIGGER trg_tenant_schema_registry_updated_at BEFORE UPDATE ON tenant_schema_registry
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- ---------- Accounting: append-only audit log ----------
-- Foreign keys have no ON DELETE on purpose: users and companies with history are
-- deactivated, never deleted. "action" has no CHECK so new actions need no migration.
CREATE TABLE audit_logs (
    id            BIGINT       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id       UUID         REFERENCES users (id),
    tenant_id     UUID         REFERENCES organizations (id),
    action        VARCHAR(40)  NOT NULL,
    resource_type VARCHAR(40),
    resource_id   VARCHAR(64),
    outcome       VARCHAR(16)  NOT NULL CHECK (outcome IN ('SUCCESS', 'DENIED', 'FAILURE')),
    ip_address    INET,
    user_agent    VARCHAR(255),
    request_id    VARCHAR(36),
    details       JSONB,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX ix_audit_logs_tenant_created ON audit_logs (tenant_id, created_at DESC);
CREATE INDEX ix_audit_logs_user_created   ON audit_logs (user_id, created_at DESC);

CREATE FUNCTION audit_logs_immutable() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'audit_logs is append-only';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_audit_logs_immutable BEFORE UPDATE OR DELETE ON audit_logs
    FOR EACH ROW EXECUTE FUNCTION audit_logs_immutable();
