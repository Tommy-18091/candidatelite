#!/usr/bin/env bash
# CandidateLite in one go: from a fresh unzip to a running application with demo data.
#   sh quickstart.sh                set up the database (first time only), start, load demo data
#   sh quickstart.sh --with-tests   the same, then the 78 JUnit tests and the 45 API tests (HTML reports),
#                                   and remove the test data they created
# Safe to run again: every step skips what is already done. Run as your normal user (not sudo);
# on Linux, the one-time database setup asks for your sudo password once.
[ -n "${BASH_VERSION:-}" ] || exec bash "$0" "$@"   # started as "sh quickstart.sh"
set -euo pipefail
cd "$(dirname "$0")"
source scripts/common.sh                            # APP_URL, PROPS, die(), use_app_login(); refuses root

WITH_TESTS=false
case "${1:-}" in
  "")           ;;
  --with-tests) WITH_TESTS=true ;;
  *) die "Usage: sh quickstart.sh [--with-tests]" ;;
esac
step() { printf '\n==> %s\n' "$*"; }

step "1/4 Checking requirements"
for cmd in psql curl; do
  command -v "$cmd" >/dev/null || die "Missing '$cmd'. Install PostgreSQL 14+ (server and client), and curl."
done
source bin/java-home.sh
[ -n "${JAVA_HOME:-}" ] || command -v java >/dev/null \
  || die "No bundled Java runtime for $(uname -s) $(uname -m): install Java 17+ or set JAVA_HOME."
echo "PostgreSQL client $(psql --version | awk '{print $3}'), Java ${JAVA_HOME:-on the PATH}"

step "2/4 Database"
if [ -f "$PROPS" ] && (use_app_login && psql -d "$DB" -Atc 'SELECT 1' >/dev/null 2>&1); then
  echo "Already set up: conf/candidatelite.properties connects to the database."
else
  bash scripts/setup-database.sh
fi

step "3/4 Application"
bash bin/tomcat.sh start

step "4/4 Demo data"
bash scripts/seed-demo-data.sh

STATUS=0
if $WITH_TESTS; then
  step "Automated tests: JUnit (unit + integration)"
  bash automated_testcase/run-tests.sh || STATUS=$?
  # Tomcat's rate limiter allows ~300 API calls a minute per IP; both suites together make more
  step "Waiting 65 s for Tomcat's rate-limit window (300 API calls a minute per IP) to reset"
  sleep 65
  step "Automated tests: API suite (REST Assured)"
  bash automated_testcase/run-tests.sh api || STATUS=$?
  step "Removing the test data"
  bash automated_testcase/cleanup-test-data.sh --yes
fi

cat <<EOF

==> Done. CandidateLite is running: $APP_URL
    (the browser warns once about the self-signed certificate: Advanced -> Proceed)
    Logins: printed under "4/4 Demo data" above.
    Logs:   tail -f logs/application.log
    Tests:  sh automated_testcase/run-tests.sh   (and: run-tests.sh api)
    Test reports: automated_testcase/report/test-report.html, api-test-report.html
    Stop:   sh bin/tomcat.sh stop
EOF
[ "$STATUS" -eq 0 ] || echo "Some automated tests failed: see the output above." >&2
exit "$STATUS"
