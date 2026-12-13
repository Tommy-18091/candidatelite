#!/usr/bin/env bash
# Build and deploy CandidateLite to the bundled Tomcat as the ROOT web application.
#   scripts/deploy.sh            build backend (+ frontend if present), deploy, restart
#   scripts/deploy.sh --no-ui    skip the Ember build
set -euo pipefail
source "$(dirname "$0")/../deployment/env.sh"

BUILD_UI=true
[ "${1:-}" = "--no-ui" ] && BUILD_UI=false

if [ ! -f "$CATALINA_BASE/conf/candidatelite.properties" ]; then
  echo "Missing $CATALINA_BASE/conf/candidatelite.properties. Run deployment/tomcat/scripts/setup-database.sh" >&2
  exit 1
fi

if $BUILD_UI && [ -f "$DEV_ROOT/frontend/package.json" ]; then
  echo "==> Building frontend"
  export NVM_DIR="${NVM_DIR:-$HOME/.nvm}"
  # shellcheck disable=SC1091
  [ -s "$NVM_DIR/nvm.sh" ] && . "$NVM_DIR/nvm.sh" && nvm use --silent 22 >/dev/null
  (cd "$DEV_ROOT/frontend" && npm run build)
fi

echo "==> Building backend WAR"
(cd "$DEV_ROOT/backend" && ./mvnw -q -B -DskipTests clean package)

"$(dirname "$0")/tomcat.sh" stop

# One-time: move Tomcat's sample apps (ROOT, docs, examples, manager, host-manager) aside.
# They are not needed and are a security risk; moved, not deleted, so it is reversible.
if [ ! -d "$CATALINA_BASE/webapps.dist" ]; then
  mkdir -p "$CATALINA_BASE/webapps.dist"
  for app in ROOT docs examples manager host-manager; do
    [ -e "$CATALINA_BASE/webapps/$app" ] && mv "$CATALINA_BASE/webapps/$app" "$CATALINA_BASE/webapps.dist/"
  done
fi

echo "==> Deploying"
# bin/setenv.sh, bin/tomcat.sh, conf/*.example, conf/candidatelite-logback.xml, automated_testcase/ and scripts/ (setup, reset, seed) ship inside Tomcat
cp -R "$DEV_ROOT/deployment/tomcat/." "$CATALINA_BASE/"
chmod +x "$CATALINA_BASE/quickstart.sh" "$CATALINA_BASE/bin/"*.sh "$CATALINA_BASE/scripts/"*.sh "$CATALINA_BASE/automated_testcase/"*.sh
# The automated tests, runnable from Tomcat alone (automated_testcase/run-tests.sh)
"$(dirname "$0")/build-test-bundle.sh"
# The demo-data loader runs on the bundled Java runtime (a JRE, no compiler): compile it here
"$JAVA_HOME/bin/javac" --release 17 -d "$CATALINA_BASE/scripts/seed" "$DEV_ROOT/deployment/tomcat/scripts/seed/SeedDemoData.java"
[ -d "$CATALINA_BASE/jre" ] || echo "Note: no bundled Java runtimes yet. Run scripts/fetch-java-runtimes.sh before packaging." >&2
rm -rf "$CATALINA_BASE/webapps/ROOT" "$CATALINA_BASE/webapps/ROOT.war"
cp "$DEV_ROOT/backend/target/candidatelite.war" "$CATALINA_BASE/webapps/ROOT.war"

"$(dirname "$0")/tomcat.sh" start
