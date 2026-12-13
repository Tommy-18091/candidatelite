#!/bin/sh
# Sourced by catalina.sh (POSIX sh) on every start; copied here by scripts/deploy.sh.
# Run Tomcat on the bundled Java runtime (jre/<platform>), see bin/java-home.sh.
. "$CATALINA_HOME/bin/java-home.sh"
CATALINA_OPTS="$CATALINA_OPTS -Xms256m -Xmx768m -Dfile.encoding=UTF-8 -Duser.timezone=UTC"
# Application log: logs/application.log, configured in conf/candidatelite-logback.xml
CATALINA_OPTS="$CATALINA_OPTS -Dlogback.configurationFile=$CATALINA_BASE/conf/candidatelite-logback.xml"
export CATALINA_OPTS
