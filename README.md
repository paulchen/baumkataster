# Baumkataster

The new Kotlin service stores municipal tree data in PostgreSQL with PostGIS.
It supports manual and scheduled imports from Vienna's public tree registry.
The public tree API is planned for M3.

| Path | Purpose |
| --- | --- |
| `backend/` | Standalone Kotlin and Spring Boot Gradle project |
| `compose.yaml`, `compose.local.yaml`, `deployment/` | Service definitions, local build override and database initialization |
| `docs/foundation.md` | Development, schema and troubleshooting |
| `BaumkatasterWien/` | Existing Android app |
| `web/` | Existing PHP service and import scripts |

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

## Start locally

Install Docker Engine with BuildKit and Docker Compose v2 or newer. Run the
following commands at the repository root. On first setup, generate two local
passwords using OpenSSL or fill in a copy of `.env.example`. Keep the same
`.env` file for the lifetime of the database volume.

```sh
if [ ! -e .env ]; then
  (umask 077
   printf 'POSTGRES_PASSWORD=%s\nDB_PASSWORD=%s\n' "$(openssl rand -hex 32)" "$(openssl rand -hex 32)" > .env)
fi
```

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
PostgreSQL is accessible only inside the Compose network. No production data
or municipal downloads are needed.

```sh
docker compose ps
docker compose logs --tail 100 backend
docker compose down
```

The last command retains the database volume. See the [foundation guide](docs/foundation.md)
for Gradle tests, database inspection and configuration.

## Import Vienna trees

Run these commands from the repository root with the passwords configured
above. The local override uses the code in this checkout, including changes
on the modernization branch that have not yet been published to GHCR.

```sh
docker compose -f compose.yaml -f compose.local.yaml run --rm backend import WIEN --dry-run
docker compose -f compose.yaml -f compose.local.yaml run --rm backend import WIEN
```

The first command validates a complete snapshot and logs proposed changes.
The second applies them to the shared database. Scheduling is off by default.
See [import operations](docs/imports.md) for the schedule, limits and run history.

Datenquelle: Stadt Wien – [data.wien.gv.at](https://data.wien.gv.at/)
([CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)).
The importer normalizes measurements, names and locations.
