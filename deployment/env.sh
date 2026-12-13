#!/usr/bin/env bash
# Locations of the bundled runtime (outside Git, next to development-files/).
# Override any of these in the environment if your layout differs.
DEV_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
BUNDLE_ROOT="${BUNDLE_ROOT:-$(cd "$DEV_ROOT/.." && pwd)}"
export JAVA_HOME="${CANDIDATELITE_JAVA_HOME:-$BUNDLE_ROOT/jdk17}"
export CATALINA_HOME="${CANDIDATELITE_CATALINA_HOME:-$BUNDLE_ROOT/apache-tomcat-10.1.63}"
export CATALINA_BASE="${CATALINA_BASE:-$CATALINA_HOME}"
# PID file lets shutdown.sh wait for the JVM to exit (and force-kill after the timeout)
export CATALINA_PID="$CATALINA_BASE/temp/catalina.pid"
export PATH="$JAVA_HOME/bin:$PATH"
export APP_URL="${APP_URL:-https://localhost:8443}"
