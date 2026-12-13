#!/usr/bin/env bash
# Start/stop the bundled Tomcat.   Usage: scripts/tomcat.sh start|stop|restart|status|log
# Runs deployment/tomcat/bin/tomcat.sh, the same script that ships as $CATALINA_HOME/bin/tomcat.sh.
source "$(dirname "$0")/../deployment/env.sh"
exec "$DEV_ROOT/deployment/tomcat/bin/tomcat.sh" "$@"
