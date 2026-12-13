#!/usr/bin/env bash
# Regenerates the readable schema copies in database/ from the Flyway migrations.
set -euo pipefail
R="$(cd "$(dirname "$0")/.." && pwd)"
M="$R/backend/src/main/resources/db"
cat "$M"/controlplane/V*.sql > "$R/database/control-plane-schema.sql"
cat "$M"/tenant/V*.sql > "$R/database/tenant-schema.sql"
echo "Updated database/control-plane-schema.sql and database/tenant-schema.sql"
