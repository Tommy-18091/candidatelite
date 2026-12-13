# Shared by the scripts in this folder (sourced, not run). Shipped as $CATALINA_HOME/scripts/.
SCRIPTS_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
export CATALINA_HOME="${CATALINA_HOME:-$(cd "$SCRIPTS_DIR/.." && pwd)}"
export CATALINA_BASE="${CATALINA_BASE:-$CATALINA_HOME}"
export APP_URL="${APP_URL:-https://localhost:8443}"
CERT="$CATALINA_BASE/conf/ssl/candidatelite.crt"   # trusted by the scripts (self-signed)
PROPS="$CATALINA_BASE/conf/candidatelite.properties"
TOMCAT_SH="$SCRIPTS_DIR/../bin/tomcat.sh"

die() { echo "$*" >&2; exit 1; }
[ "$(id -u)" -ne 0 ] || die "Run this as your normal user, without sudo: it asks for sudo itself when it needs to."
prop() { grep "^$1=" "$PROPS" | cut -d= -f2-; }

# psql as the application role, with the connection settings from conf/candidatelite.properties.
use_app_login() {
  [ -f "$PROPS" ] || die "Missing $PROPS. Run scripts/setup-database.sh first."
  export PGHOST="$(prop db.server.default.host)" PGPORT="$(prop db.server.default.port)"
  export PGUSER="$(prop db.server.default.username)" PGPASSWORD="$(prop db.server.default.password)"
  DB="$(prop app.database)"; DB="${DB:-candidatelite}"
  [[ "$DB" =~ ^[a-z_][a-z0-9_]*$ ]] || die "Invalid app.database in $PROPS"
}

# psql as the PostgreSQL superuser. Linux packages: the "postgres" OS account (sudo asks for
# your password). macOS (Homebrew, Postgres.app): your own account. Anything else, e.g. Docker:
#   PSQL_ADMIN="psql -h localhost -U postgres" scripts/setup-database.sh
psql_admin() {
  if [ -n "${PSQL_ADMIN:-}" ]; then
    $PSQL_ADMIN "$@"
  elif [ "$(uname)" = "Linux" ] && id postgres >/dev/null 2>&1; then
    (cd / && sudo -u postgres psql "$@")
  else
    psql -d postgres "$@"
  fi
}
