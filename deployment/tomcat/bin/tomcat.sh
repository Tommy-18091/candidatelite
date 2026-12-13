#!/usr/bin/env bash
# Start/stop CandidateLite.   Usage: bin/tomcat.sh [start|stop|restart|status|log]   (default: start)
# The application is webapps/ROOT.war, served at https://localhost:8443 (http://localhost:8080 redirects).
# Runs on the Java runtime bundled in jre/ (see bin/java-home.sh): no Java to install.
# Re-run with bash when started as "sh script.sh" (dash has no pipefail)
[ -n "${BASH_VERSION:-}" ] || exec bash "$0" "$@"
set -euo pipefail
export CATALINA_HOME="${CATALINA_HOME:-$(cd "$(dirname "$0")/.." && pwd)}"
export CATALINA_BASE="${CATALINA_BASE:-$CATALINA_HOME}"
# PID file lets shutdown.sh wait for the JVM to exit (and force-kill after the timeout)
export CATALINA_PID="$CATALINA_BASE/temp/catalina.pid"
APP_URL="${APP_URL:-https://localhost:8443}"
CERT="$CATALINA_BASE/conf/ssl/candidatelite.crt"
[ "$(id -u)" -ne 0 ] || { echo "Run this as your normal user, without sudo." >&2; exit 1; }
source "$(dirname "$0")/java-home.sh"

is_running() { [ -f "$CATALINA_PID" ] && kill -0 "$(cat "$CATALINA_PID")" 2>/dev/null; }

check_setup() {
  [ -f "$CATALINA_BASE/conf/candidatelite.properties" ] \
    || { echo "Missing conf/candidatelite.properties. Run scripts/setup-database.sh first." >&2; exit 1; }
  [ -n "${JAVA_HOME:-}" ] || command -v java >/dev/null \
    || { echo "No bundled Java runtime for $(uname -s) $(uname -m): install Java 17+ or set JAVA_HOME." >&2; exit 1; }
  # HTTPS key + self-signed certificate, created on first start (scripts/create-certificate.sh)
  [ -f "$CERT" ] || "$(dirname "$0")/../scripts/create-certificate.sh"
}

wait_ready() {
  for _ in $(seq 1 90); do
    if curl -fs --cacert "$CERT" "$APP_URL/api/health" >/dev/null 2>&1; then echo "Ready: $APP_URL"; return 0; fi
    sleep 1
  done
  echo "Not ready after 90s. See: $CATALINA_BASE/logs/catalina.out" >&2; return 1
}

case "${1:-start}" in
  start)   if is_running; then echo "Already running: $APP_URL"
           else check_setup; echo "Starting with Java: ${JAVA_HOME:-java on the PATH}"
             "$CATALINA_HOME/bin/startup.sh" >/dev/null; wait_ready; fi ;;
  stop)    if is_running; then "$CATALINA_HOME/bin/shutdown.sh" 20 -force >/dev/null 2>&1 || true
             rm -f "$CATALINA_PID"; echo "Stopped"; else echo "Not running"; fi ;;
  restart) "$0" stop; "$0" start ;;
  status)  is_running && echo "Running: $APP_URL" || echo "Stopped" ;;
  log)     tail -n 200 -F "$CATALINA_BASE/logs/application.log" ;;
  *) echo "Usage: $0 start|stop|restart|status|log" >&2; exit 2 ;;
esac
