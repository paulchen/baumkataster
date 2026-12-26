# Baumkataster

Explore municipal trees in Wien, Graz, Linz and Innsbruck on Android.
[Releases](https://github.com/paulchen/baumkataster/releases) ·
[Privacy / Datenschutz](PRIVACY.md) ·
[Support](https://github.com/paulchen/baumkataster/issues)

Please keep locations and personal information out of public issues.
For privacy requests contact Paul Staroch at android@rueckgr.at.

The new Kotlin service stores municipal tree data in PostgreSQL with PostGIS.
It imports trees from Vienna, Graz, Linz and Innsbruck on first startup.
Manual refreshes and an optional monthly schedule are also available.
The [read-only JSON API](docs/api.md) serves map markers, tree details
and municipality metadata.

| Path | Purpose |
| --- | --- |
| `backend/` | Standalone Kotlin and Spring Boot Gradle project |
| `compose.yaml`, `compose.local.yaml`, `deployment/` | Service definitions, local build override and database initialization |
| `docs/foundation.md` | Development, schema and troubleshooting |
| [Backend operations](docs/operations.md) | Production configuration, monitoring, backups and recovery |
| `docs/api.md` | API v1 examples, coordinate order and response fields |
| [`BaumkatasterWien/`](BaumkatasterWien/README.md) | Kotlin and Compose Android client, build and device setup |
| [Publication](docs/publication.md) | Store listing, screenshots, permissions and notices |
| [Rollout](docs/rollout.md) | Release checks, monitoring, recovery and legacy retirement |

## Backend builds on GitHub

Every push triggers the [Backend build workflow](.github/workflows/backend.yml).
To start it manually, go to **Actions → Backend build → Run workflow**,
choose a branch and select **Run workflow**.

Both jobs run on Ubuntu 26.04. The first builds the backend with JDK 25
and runs the integration tests against a
temporary PostGIS container. To download the executable JAR, open a successful
run under **Actions → Backend build** and select **baumkataster-backend** under
**Artifacts**. GitHub keeps the artifact for 14 days. Deployment remains manual.

After the tests pass, the workflow builds the backend Docker image. Only
runs on the default branch (`master`) publish to GitHub Container Registry,
including manual runs.
Each published commit gets a `sha-<full-commit-SHA>` tag. The branch tip also
gets `latest`. For example, to pull the current image, run

```sh
docker pull ghcr.io/paulchen/baumkataster-backend:latest
```

The workflow uses the repository's built-in `GITHUB_TOKEN` with package write
access. GitHub defaults new packages to private. For private images, sign in
to `ghcr.io` with an account that has package read access before pulling.
See [GitHub's registry guide](https://docs.github.com/en/packages/working-with-a-github-packages-registry/working-with-the-container-registry).

## Backend benchmarks on GitHub

The separate [Backend benchmark workflow](.github/workflows/backend-benchmark.yml)
runs on Mondays at 04:17 UTC and on demand. For a pre-release check, go to
**Actions → Backend benchmark → Run workflow** and select the release branch.
The [benchmark guide](docs/performance.md#github-actions) covers activation,
the job summary and the downloadable JSON report.

## Start locally

**Upgrading from PostgreSQL 17?** [Migrate your existing data](docs/foundation.md#upgrade-from-postgresql-17)
before running `docker compose up`. PostgreSQL 19 starts with a new volume.

Install Docker Engine with BuildKit and Docker Compose v2 or newer. Run the
following commands at the repository root. On first setup, generate two local
passwords using OpenSSL or fill in a copy of `.env.example`. Keep the same
`.env` file for the lifetime of the database volume.
If your checkout uses a restrictive umask, run `chmod 644 deployment/20-create-app.sh`
so PostgreSQL can read the bootstrap script on first startup.

```sh
if [ ! -e .env ]; then
  (umask 077
   printf 'POSTGRES_PASSWORD=%s\nDB_PASSWORD=%s\n' "$(openssl rand -hex 32)" "$(openssl rand -hex 32)" > .env)
fi
```

By default the server downloads municipal data in the background on first
startup. For an offline start or to preview imports first, set
`IMPORT_INITIAL_ENABLED=false` in `.env` before starting the server.

### Pull the published backend (default)

Compose pulls `ghcr.io/paulchen/baumkataster-backend:latest` on each startup
with `up`. Set `BACKEND_TAG=sha-<full-commit-SHA>` in `.env` to select a
specific published build. For a private package, run `docker login ghcr.io` first.

```sh
docker compose up -d --wait
```

### Build the backend locally

For development or before the first image is published, use both Compose files.
The override builds `baumkataster-backend:local` from `backend/` and skips GHCR.
Both modes use the same database volume for the same Compose project.

```sh
docker compose -f compose.yaml -f compose.local.yaml up -d --wait
```

### Check either setup

```sh
curl -fsS http://127.0.0.1:8080/actuator/health
```

Look for HTTP 200 and `"status":"UP"`. Compose binds the API to loopback.
PostgreSQL is accessible only inside the Compose network. The health check
and `--wait` can succeed while the initial import is still running.
Check the [import history](docs/imports.md#initial-import) for completion.

```sh
docker compose ps
docker compose logs --tail 100 backend
docker compose down
```

The last command retains the database volume. See the [foundation guide](docs/foundation.md)
for Gradle tests, database inspection and configuration.

## Query the registry

The municipality list is available during the initial import. The map query
returns trees as each municipality finishes. Use the local build above until
your selected GHCR image includes the API.

```sh
curl -fsS http://127.0.0.1:8080/api/v1/municipalities
curl -fsS 'http://127.0.0.1:8080/api/v1/trees?bbox=16.369,48.207,16.377,48.211'
```

Supply `bbox` in **west,south,east,north** order, with longitude first.
Explore the running backend in [Swagger UI](http://127.0.0.1:8080/swagger-ui.html)
or download its [OpenAPI document](http://127.0.0.1:8080/v3/api-docs).
See the [API guide](docs/api.md) for caching, limits and examples.
Run `backend/benchmark/run.sh` for an [isolated load test](docs/performance.md).

## Import municipal trees

For a manual refresh, let any initial import finish first. Run these commands
from the repository root. The local override uses the code in this checkout, including changes
on the modernization branch that have not yet been published to GHCR.

```sh
docker compose -f compose.yaml -f compose.local.yaml run --rm backend import ALL --dry-run
docker compose -f compose.yaml -f compose.local.yaml run --rm backend import ALL
```

Use `WIEN`, `GRAZ`, `LINZ` or `INNSBRUCK` in place of `ALL` to run a single city.
The first command previews changes. The second applies them to the shared
database, committing each city independently. Scheduling is off by default.
See [import operations](docs/imports.md) for the schedule, limits and run history.

Datenquelle: Stadt Wien – [data.wien.gv.at](https://data.wien.gv.at/)
([CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)).
Additional data from Stadt Graz / Holding Graz, Stadt Linz and Stadt Innsbruck.
The importer normalizes measurements, names and locations. See the
[source and licence notes](docs/imports.md#municipal-sources).
