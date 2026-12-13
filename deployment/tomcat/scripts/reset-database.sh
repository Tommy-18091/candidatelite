#!/usr/bin/env bash
# DESTRUCTIVE: stops Tomcat, drops the database "candidatelite" (all companies, users,
# candidates and the audit log) and recreates it empty. Asks first unless --yes.
# Afterwards: bin/tomcat.sh start, then scripts/seed-demo-data.sh
# Re-run with bash when started as "sh script.sh" (dash has no pipefail)
[ -n "${BASH_VERSION:-}" ] || exec bash "$0" "$@"
set -euo pipefail
source "$(dirname "$0")/common.sh"
use_app_login

if [ "${1:-}" != "--yes" ]; then
  read -r -p "Drop and recreate database '$DB' (all data lost)? [y/N] " ok
  [ "$ok" = "y" ] || { echo "Aborted"; exit 1; }
fi

"$TOMCAT_SH" stop
psql -d postgres -q -c "DROP DATABASE IF EXISTS \"$DB\" WITH (FORCE)"
"$SCRIPTS_DIR/setup-database.sh"
