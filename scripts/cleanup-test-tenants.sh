#!/usr/bin/env bash
# Removes the companies named "test_*" that the integration/UI tests create (asks first unless --yes).
# Runs deployment/tomcat/automated_testcase/cleanup-test-data.sh, which ships inside Tomcat.
source "$(dirname "$0")/../deployment/env.sh"
exec "$DEV_ROOT/deployment/tomcat/automated_testcase/cleanup-test-data.sh" "$@"
