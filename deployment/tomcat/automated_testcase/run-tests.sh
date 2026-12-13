#!/usr/bin/env bash
# Runs CandidateLite's automated tests on the bundled Java runtime (no Maven, no JDK needed).
#   automated_testcase/run-tests.sh               the 78 JUnit tests: unit + integration (default)
#   automated_testcase/run-tests.sh unit          unit tests only (no running app needed)
#   automated_testcase/run-tests.sh integration   integration tests only (app must be running)
#   automated_testcase/run-tests.sh api           the 45-test REST Assured API suite (app must be running);
#                                                 run it a minute after the JUnit tests (Tomcat's rate limit)
# Results: a summary per test group on screen, and a readable HTML report:
#   automated_testcase/report/test-report.html      (all, unit, integration)
#   automated_testcase/report/api-test-report.html  (api: every HTTP call with request and response)
# Integration tests create companies named "test_*": remove them with cleanup-test-data.sh.
[ -n "${BASH_VERSION:-}" ] || exec bash "$0" "$@"   # started as "sh run-tests.sh"
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
source "$HERE/../scripts/common.sh"
source "$CATALINA_HOME/bin/java-home.sh"
JAVA="${JAVA_HOME:+$JAVA_HOME/bin/}java"
command -v "$JAVA" >/dev/null || die "No Java runtime found (bundled jre/ missing for $(uname -s) $(uname -m))."

SUITE="${1:-all}"
case "$SUITE" in
  unit)        INCLUDE='^.*Test$' ;;
  integration) INCLUDE='^.*IT$' ;;
  api)         INCLUDE='^.*ApiSpec$' ;;
  all)         INCLUDE='^.*(Test|IT)$' ;;
  *) die "Usage: $0 [unit|integration|api|all]" ;;
esac

# The application's code and libraries, as Tomcat unpacked them from webapps/ROOT.war
APP_LIB="$CATALINA_BASE/webapps/ROOT/WEB-INF/lib"
[ -d "$APP_LIB" ] || die "webapps/ROOT is not unpacked yet. Start the application once: bin/tomcat.sh start"

if [ "$SUITE" != unit ]; then
  curl -fs --cacert "$CERT" "$APP_URL/api/health" >/dev/null 2>&1 \
    || die "The application is not running at $APP_URL. Start it first: bin/tomcat.sh start"
  [ -f "$PROPS" ] || die "Missing $PROPS. Run scripts/setup-database.sh first."
fi

MOCKITO="$(ls "$HERE"/lib/mockito-core-*.jar)"
# One class path for everything (tests, JUnit, Mockito, the application and its libraries):
# Mockito's agent is loaded by the JVM's class loader and must see Byte Buddy there.
CP="$HERE/lib/*:$APP_LIB/*:$CATALINA_HOME/lib/servlet-api.jar"

echo "Running $SUITE tests against $APP_URL with Java: ${JAVA_HOME:-system}"
if [ "$SUITE" = api ]; then
  REPORT="$HERE/report/api-test-report.html"; TITLE="CandidateLite API test report"
else
  REPORT="$HERE/report/test-report.html";     TITLE="CandidateLite automated test report"
fi
rm -rf "$HERE/reports" "$REPORT"
set +e
"$JAVA" -javaagent:"$MOCKITO" -Xshare:off \
  -Dlogback.configurationFile="$HERE/logback-tests.xml" \
  -Dit.base.url="$APP_URL" -Dit.cert="$CERT" -Dit.config="$PROPS" \
  -Dcandidatelite.report="$REPORT" -Dcandidatelite.report.title="$TITLE" \
  -cp "$CP" org.junit.platform.console.ConsoleLauncher execute \
  --scan-class-path "$HERE/lib/candidatelite-tests.jar" \
  --include-classname "$INCLUDE" \
  --details=none --disable-banner
STATUS=$?
set -e
if [ "$SUITE" != unit ]; then
  echo "Integration tests leave companies named test_* in the database: automated_testcase/cleanup-test-data.sh removes them."
fi
exit $STATUS
