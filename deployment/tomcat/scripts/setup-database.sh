#!/usr/bin/env bash
# One-time setup. Creates the PostgreSQL role "candidatelite_app" and the empty database
# "candidatelite", and writes conf/candidatelite.properties with a generated password.
# Tables are created by the application (Flyway) when Tomcat starts.
# Safe to run again: it never drops anything and keeps an existing properties file.
# Re-run with bash when started as "sh script.sh" (dash has no pipefail)
[ -n "${BASH_VERSION:-}" ] || exec bash "$0" "$@"
set -euo pipefail
source "$(dirname "$0")/common.sh"

command -v psql >/dev/null || die "psql not found. Install PostgreSQL 14 or newer (server and client)."

if [ ! -f "$PROPS" ]; then
  password="$(od -An -N16 -tx1 /dev/urandom | tr -d ' \n')"
  (umask 077 && sed "s/^db.server.default.password=.*/db.server.default.password=$password/" \
      "$SCRIPTS_DIR/../conf/candidatelite.properties.example" > "$PROPS")
  echo "Wrote $PROPS (generated database password)"
fi

echo "Creating role candidatelite_app and database candidatelite (as the PostgreSQL superuser)..."
psql_admin -q -v ON_ERROR_STOP=1 -v app_password="'$(prop db.server.default.password)'" \
  < "$SCRIPTS_DIR/sql/00-role-and-database.sql"
echo "Database ready. Next: bin/tomcat.sh start"
