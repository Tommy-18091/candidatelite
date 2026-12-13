#!/usr/bin/env bash
# DESTRUCTIVE: drops and recreates the database "candidatelite" (asks first unless --yes).
# Runs deployment/tomcat/scripts/reset-database.sh, which ships as $CATALINA_HOME/scripts/.
source "$(dirname "$0")/../deployment/env.sh"
exec "$DEV_ROOT/deployment/tomcat/scripts/reset-database.sh" "$@"
