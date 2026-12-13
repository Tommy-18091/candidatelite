#!/usr/bin/env bash
# Loads the demo company through the API (runs scripts/seed/SeedDemoData on the bundled Java).
# Start Tomcat first: bin/tomcat.sh start. Safe to run again: it then only prints the logins.
[ -n "${BASH_VERSION:-}" ] || exec bash "$0" "$@"
set -euo pipefail
source "$(dirname "$0")/common.sh"
source "$SCRIPTS_DIR/../bin/java-home.sh"
JAVA="${JAVA_HOME:+$JAVA_HOME/bin/}java"
command -v "$JAVA" >/dev/null || die "Java not found (no bundled runtime for $(uname -s) $(uname -m))."
exec "$JAVA" -Dcandidatelite.cert="$CERT" -cp "$SCRIPTS_DIR/seed" SeedDemoData
