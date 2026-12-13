# Database scripts

One PostgreSQL database, `candidatelite`:

| Schema | Contents | Created by |
|---|---|---|
| `public` | AAA tables (`users`, `organizations`, `user_organizations`, `audit_logs`) and `tenant_schema_registry` | Flyway at startup (`db/controlplane`) |
| `db<organization id>` | One per organization (UUID without hyphens), e.g. `db4ae6ac9611374813ab664c68341aaae1`: `tenant_metadata` + candidate tables | The application at sign-up, then Flyway (`db/tenant`) |

| File | Purpose |
|---|---|
| `control-plane-schema.sql` | Readable copy of the `public` schema migrations. |
| `tenant-schema.sql` | Readable copy of the tenant schema migrations. |

Edit the migrations under `backend/src/main/resources/db/`, not the copies. `scripts/sync-schema-copies.sh` regenerates the copies.
The bootstrap SQL (role `candidatelite_app`, empty database `candidatelite`) is `deployment/tomcat/scripts/sql/00-role-and-database.sql`,
run by `scripts/setup-database.sh` in Tomcat. `scripts/reset-database.sh` drops and recreates the database (destructive, asks first).

**Never edit a migration that has been applied**, not even a comment: Flyway checksums them. Add a new `V<n>__` file; `MigrationChecksumTest` fails the build otherwise.
