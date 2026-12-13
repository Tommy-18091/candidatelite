#!/usr/bin/env bash
# Fills Tomcat's automated_testcase/ folder (D-123) so the tests run from the Tomcat folder alone:
#   lib/candidatelite-tests.jar   the compiled tests (backend/src/test)
#   lib/                          JUnit console runner + Mockito (test-only libraries; the
#                                 application's own libraries are used from webapps/ROOT)
#   src/                          the test sources, to read
# run-tests.sh, cleanup-test-data.sh and README.md come from deployment/tomcat/automated_testcase.
# Called by scripts/deploy.sh after the backend build (which compiles the tests).
set -euo pipefail
source "$(dirname "$0")/../deployment/env.sh"
BACKEND="$DEV_ROOT/backend"
OUT="$CATALINA_BASE/automated_testcase"
[ -d "$BACKEND/target/test-classes" ] || { echo "No compiled tests. Run scripts/deploy.sh first." >&2; exit 1; }
JUNIT_VERSION="$(sed -n 's|.*<junit.version>\(.*\)</junit.version>.*|\1|p' "$BACKEND/pom.xml")"

rm -rf "$OUT/lib" "$OUT/src" "$OUT/reports"
mkdir -p "$OUT/lib"
"$JAVA_HOME/bin/jar" --create --file "$OUT/lib/candidatelite-tests.jar" -C "$BACKEND/target/test-classes" .
cp -R "$BACKEND/src/test/java" "$OUT/src"

cd "$BACKEND"
./mvnw -q -B dependency:copy -Dmdep.useBaseVersion=true \
  -Dartifact="org.junit.platform:junit-platform-console-standalone:$JUNIT_VERSION" -DoutputDirectory="$OUT/lib"
# Test-only libraries (Mockito, REST Assured and theirs). JUnit comes in the console jar above,
# the servlet API from Tomcat, and everything the application has from webapps/ROOT/WEB-INF/lib.
./mvnw -q -B dependency:copy-dependencies -DincludeScope=test -DoutputDirectory="$OUT/lib" \
  -DexcludeGroupIds=org.junit.jupiter,org.junit.platform,org.opentest4j,org.apiguardian,jakarta.servlet
APP_LIB="$BACKEND/target/candidatelite/WEB-INF/lib"
for j in "$OUT"/lib/*.jar; do
  name="$(basename "$j")"
  case "$name" in candidatelite-tests.jar|junit-platform-console-standalone-*) continue ;; esac
  if [ -f "$APP_LIB/$name" ]; then rm "$j"; continue; fi      # same jar as the application's
  stem="${name%-[0-9]*}"
  if ls "$APP_LIB/$stem"-[0-9]*.jar >/dev/null 2>&1; then     # another version of an application library
    echo "Note: using the application's $(basename "$(ls "$APP_LIB/$stem"-[0-9]*.jar | head -1)") instead of $name" >&2
    rm "$j"
  fi
done
echo "Tests packaged in $OUT: $(ls "$OUT/lib" | tr '\n' ' ')"
