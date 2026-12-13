# Sourced (POSIX sh) by bin/setenv.sh, bin/tomcat.sh and scripts/seed-demo-data.sh.
# Points JAVA_HOME at the Java 17 runtime bundled in $CATALINA_HOME/jre for this OS and CPU,
# so nothing has to be installed. Unknown platform: JAVA_HOME / the "java" on the PATH is used.
case "$(uname -s)-$(uname -m)" in
  Linux-x86_64)            _cl_platform=linux-x64 ;;
  Darwin-arm64)            _cl_platform=macos-aarch64 ;;
  Darwin-x86_64)           _cl_platform=macos-x64 ;;
  *)                       _cl_platform= ;;
esac
if [ -n "$_cl_platform" ] && [ -x "$CATALINA_HOME/jre/$_cl_platform/bin/java" ]; then
  JAVA_HOME="$CATALINA_HOME/jre/$_cl_platform"
  JRE_HOME="$JAVA_HOME"
  export JAVA_HOME JRE_HOME
fi
unset _cl_platform
