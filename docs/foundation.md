# Backend foundation

## Development

Use JDK 25 for the backend. Set the Gradle JVM in the IDE when opening
`backend/` as a standalone project. The Android project has its own wrapper.
On Arch Linux with OpenJDK 25 installed, the following selects the JDK for
the current shell.

```sh
export JAVA_HOME=/usr/lib/jvm/java-25-openjdk
cd backend
./gradlew clean build
```

The wrapper uses Gradle 9.9.4 and verifies the distribution checksum.
The version catalog pins Kotlin 2.4.21 and Spring Boot 4.2.1. The Boot BOM
manages library versions. Spring MVC and JDBC support synchronous SQL and
spatial operations. Flyway applies versioned schema changes at startup.

Tests need access to a working Docker daemon with bridge networking. Testcontainers
starts a separate PostGIS instance with a dynamically assigned port. The suite
checks the Spring context, migrations, municipality IDs, spatial filtering,
coordinate validation, HTTP health and the [registry API](api.md). API tests
run against a real HTTP server with local fixtures and startup imports disabled.
Compose can remain stopped.
For compilation alone, run `./gradlew assemble testClasses`.

## Local configuration

The [root quick start](../README.md) runs both services in containers. The build
stage creates the executable JAR. The runtime stage runs as UID 10001.
Only the health endpoint is exposed through Actuator. The Compose setup is for
local use. Production routing, TLS, backups and rollout belong to the release milestone.

| Setting | Meaning |
| --- | --- |
| `POSTGRES_PASSWORD` | Initial administrator password, supplied only to the database container |
| `DB_PASSWORD` | Initial application role password and JDBC credential |
| `BACKEND_PORT` | Host loopback port, defaults to 8080 |
| `API_MAX_MARKERS` | Maximum markers per viewport, from 1 to 10,000. Defaults to 5,000. Larger results return HTTP 422. |
| `BACKEND_TAG` | GHCR tag, defaults to `latest`. The local build override ignores this value. |
| `IMPORT_INITIAL_ENABLED` | Populate missing municipalities on server startup. Defaults to `true`. |
| `IMPORT_ENABLED` | Run scheduled refreshes. Defaults to `false`. |
| `DB_URL` | JDBC URL supplied to the backend by Compose |
| `DB_USER` | JDBC role, defaults to baumkataster |
| `SPRING_PROFILES_ACTIVE` | Compose selects prod for structured logging. Local Gradle runs default to dev. |

For a local JVM instead of Compose, supply a separate PostgreSQL database
with PostGIS installed in `public` and an application-owned `baumkataster`
schema. Set `DB_PASSWORD` and, if necessary, `DB_URL` and `DB_USER`
in the shell. Run `./gradlew bootRun` from `backend/`. The dev profile
binds to loopback and defaults to `jdbc:postgresql://localhost:5432/baumkataster`.
Gradle does not read the Compose .env file.

## Imports

[Import operations](imports.md) covers all four municipal feeds, command-line usage,
validation and the opt-in monthly schedule.

## Storage and migrations

The PostgreSQL 19 / PostGIS 3.7 image initializes the extension on an empty
volume. The bootstrap script creates a non-superuser login that owns the
application schema. Flyway keeps its history in that schema. Add new numbered
migrations under `backend/src/main/resources/db/migration/` after V4.
Leave previously applied migrations unchanged.

| Table | Invariants |
| --- | --- |
| `data_source` | One row per municipality. V3 enables WIEN. V4 enables GRAZ, LINZ and INNSBRUCK, and adds source dates, minimum record counts and a measurement estimate flag. |
| `tree` | A generated ID and a unique pair of source and external ID. Unknown measurements are nullable. Use equal bounds for exact measurements and preserve source text or JSON where needed. |
| `import_run` | Per-source counts and status, including dry runs. Only one running import per source. A finished run has a completion time. |

Locations use EPSG:4326 with **longitude first, latitude second**. A GiST
index supports bounding boxes. API v1 uses `west,south,east,north`. The
old PHP endpoint uses `south,west,north,east`.

Inspect a running stack from the repository root.

```sh
docker compose exec database psql -U postgres -d baumkataster
```

```sql
SELECT postgis_version();
SELECT version, success FROM baumkataster.flyway_schema_history;
SELECT id, name, enabled FROM baumkataster.data_source;
SELECT count(*) FROM baumkataster.tree
WHERE location && ST_MakeEnvelope(16.36, 48.20, 16.38, 48.22, 4326);
```

Flyway creates an empty tree table. The server then starts the
[initial import](imports.md#initial-import) in the background by default.
To check persistence after it finishes, run
`docker compose down`, repeat the startup command for your chosen image source and inspect
the migration history again. Keep the named volume. Adding `-v` to the
down command would delete it.

### Upgrade from PostgreSQL 17

Compose mounts `pgdata19` at `/var/lib/postgresql` following the
[PostGIS image layout](https://github.com/postgis/docker-postgis#postgispostgis).
Keep the old `pgdata` volume for rollback. The commands below transfer the
`baumkataster` schema, including Flyway history and sequences. The new image
installs PostGIS separately. This avoids restoring the old image's Tiger
geocoder extension, which the new image no longer provides.

Start with the **old database running**, no active imports and the same
Compose project and `.env`. If necessary, start just `database` using the old
Compose file first. From the repository root, stop on any error.

```sh
docker compose stop backend
backup=$(mktemp)
docker compose exec -T database pg_dump -U postgres -d baumkataster \
  -Fc -n baumkataster > "$backup"
```

With the updated Compose file, start only the database. On a fresh volume,
the bootstrap script creates the login and an empty schema. Drop that empty
schema before restoring. If it contains objects, stop and check the target.

```sh
chmod 644 deployment/20-create-app.sh
docker compose up -d --wait database
docker compose exec -T database psql -U postgres -d baumkataster \
  -c 'DROP SCHEMA baumkataster RESTRICT;' &&
docker compose exec -T database pg_restore -U postgres -d baumkataster \
  --single-transaction < "$backup"
docker compose exec -T database psql -U postgres -d baumkataster \
  -c 'ANALYZE baumkataster.tree; SELECT source_id, count(*) FROM baumkataster.tree GROUP BY source_id;'
```

Verify the counts, then [start the backend](../README.md#start-locally)
using your usual image source. To roll back, stop the stack and restart with
the previous Compose file and original volume. Writes made on PostgreSQL 19
will be absent from PostgreSQL 17.

## Troubleshooting

- **Unsupported Java version** — Check `./gradlew --version` and the IDE's Gradle JVM.
- **Port occupied** — Set `BACKEND_PORT` in .env and recreate the backend.
- **Authentication failed** — The initial passwords apply only on an empty volume.
  Restore the matching .env or rotate credentials in PostgreSQL and update .env together.
- **Startup failure** — Use `docker compose config -q` to validate settings and
  `docker compose logs --tail 100 database backend` to check initialization and migrations.
- **Docker fails to create a veth pair** — On Linux, compare `uname -r` with
  `ls /usr/lib/modules`. After a kernel upgrade, boot into the installed kernel
  with matching modules before retrying Compose and Testcontainers.
