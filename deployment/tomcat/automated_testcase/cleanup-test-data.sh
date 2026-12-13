#!/usr/bin/env bash
# Removes the data the integration tests create: companies named "test_*", their
# db<company id> schemas, users who only belonged to them, and their audit rows.
# Nothing else is touched. Lists what it will remove and asks first (skip with --yes),
# then restarts the application if it is running, so it forgets the removed companies.
# audit_logs is append-only; this is the one place that bypasses that trigger, inside a
# single transaction, and only for test rows.
[ -n "${BASH_VERSION:-}" ] || exec bash "$0" "$@"   # started as "sh cleanup-test-data.sh"
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
source "$HERE/../scripts/common.sh"
use_app_login

SCHEMAS=$(psql -d "$DB" -Atc "SELECT r.schema_name FROM tenant_schema_registry r
                               JOIN organizations o ON o.id = r.tenant_id
                               WHERE o.organization_name ILIKE 'test\_%' ORDER BY 1" \
          | grep -E '^db[0-9a-f]{32}$' || true)
COUNT=$(echo "$SCHEMAS" | grep -c . || true)
echo "Test companies (and schemas) to remove: $COUNT"
[ "$COUNT" -gt 0 ] || exit 0

if [ "${1:-}" != "--yes" ]; then
  read -r -p "Drop these schemas and delete their rows? [y/N] " ok
  [ "$ok" = "y" ] || { echo "Aborted"; exit 1; }
fi

{
  echo "SET client_min_messages = warning;"   # no NOTICE per dropped table
  echo "BEGIN;"
  cat <<'SQL'
CREATE TEMP TABLE t_orgs  ON COMMIT DROP AS SELECT id FROM organizations WHERE organization_name ILIKE 'test\_%';
CREATE TEMP TABLE t_users ON COMMIT DROP AS
  SELECT DISTINCT m.user_id AS id FROM user_organizations m JOIN t_orgs o ON o.id = m.organization_id
  WHERE NOT EXISTS (SELECT 1 FROM user_organizations x
                    WHERE x.user_id = m.user_id AND x.organization_id NOT IN (SELECT id FROM t_orgs));
ALTER TABLE audit_logs DISABLE TRIGGER trg_audit_logs_immutable;
DELETE FROM audit_logs WHERE tenant_id IN (SELECT id FROM t_orgs) OR user_id IN (SELECT id FROM t_users);
ALTER TABLE audit_logs ENABLE TRIGGER trg_audit_logs_immutable;
UPDATE organizations SET created_by = NULL WHERE created_by IN (SELECT id FROM t_users);
DELETE FROM organizations WHERE id IN (SELECT id FROM t_orgs);
DELETE FROM users WHERE id IN (SELECT id FROM t_users);
SQL
  for s in $SCHEMAS; do echo "DROP SCHEMA IF EXISTS \"$s\" CASCADE;"; done
  echo "COMMIT;"
} | psql -d "$DB" -v ON_ERROR_STOP=1 -q
echo "Removed $COUNT test companies."
if curl -fs --cacert "$CERT" "$APP_URL/api/health" >/dev/null 2>&1; then
  "$TOMCAT_SH" restart
fi
