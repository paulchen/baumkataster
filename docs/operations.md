# Backend operations

Run commands from the repository root on the Debian host with Docker Compose,
Bash, OpenSSL, GNU find and Python 3.9+ with Vienna timezone data.
Backend updates are manual. The host currently builds from source with
`compose.yaml` and `compose.local.yaml`. Keep that setup until the GHCR
image is available. To enable the Icinga signal on a populated source build,
set `IMPORT_HEALTH_ENABLED=true` in the host's `.env` and rebuild with
`docker compose -f compose.yaml -f compose.local.yaml up -d --wait --build`.
Keep the default monthly schedule. No schedule is installed by Git.

## Select a build

Keep [GHCR publication](../.github/workflows/backend.yml) on master.
Wait for the modernization merge and successful image job. Use the full
commit SHA from that run. Authenticate to GHCR first for a private package.

```sh
image=ghcr.io/paulchen/baumkataster-backend
docker pull "$image:sha-${commit:?Set commit to the published SHA}"
docker image inspect "$image:sha-$commit" \
  --format '{{index .Config.Labels "org.opencontainers.image.revision"}} {{json .RepoDigests}}'
```

Check the revision against the run. Record the repository digest and test
that exact image on staging before promotion. Preserve the previous digest,
Compose files, private configuration, Flyway history and a pre-upgrade dump.

## Configure Compose

Keep the existing project directory and Compose project name on upgrades.
Changing the project name selects a different volume. Check the
[PostgreSQL 17 migration](foundation.md#upgrade-from-postgresql-17) first.
For a fresh deployment follow the [password setup](../README.md#start-locally).
Keep the two independent secrets in the host's private, mode 0600 `.env`
and a secure recovery store. Changing them in the file alone does not rotate
existing database passwords. Add these settings, replacing the placeholder.

```dotenv
COMPOSE_FILE=compose.yaml:compose.production.yaml
BACKEND_DIGEST=sha256:<tested digest hex>
IMPORT_INITIAL_ENABLED=false
IMPORT_ENABLED=false
```

The [override](../compose.production.yaml) requires a digest, keeps the
database internal with persistent `pgdata19`, binds the API to loopback
and disables Swagger and OpenAPI. Docker rotates local logs at 10 MiB
per file with five files per service. Check log collector compatibility
before switching drivers. The current Hetzner host keeps Apache
[combined logs](https://httpd.apache.org/docs/2.4/mod/mod_log_config.html)
locally for one year. The request line includes viewport queries and IDs.
Restrict access. Review the need for this retention before publishing.
For monitoring prefer aggregate status and duration metrics. Combined logs
lack duration. If switching to reduced logging, omit query strings and
update the [privacy policy](../PRIVACY.md) and Android text at the same time.

```sh
docker compose config -q
docker compose config --images
docker compose up -d --wait database
```

On an existing populated database, proceed to backend startup below.
On an empty database complete the first import **before** waiting for
backend health.

## HTTPS

The production Android base URL is
`https://android.rueckgr.at/baumkataster/api/v1/`. The
[Apache snippet](../deployment/apache.conf) shows the required mapping
in the existing TLS virtual host with mod_proxy and mod_proxy_http.
Check existing rules before adding it. Preserve unrelated routes.
Use `apachectl configtest` before reloading. If migrating to Nginx,
use the [alternative location](../deployment/nginx.conf) and `nginx -t`.
Both examples assume loopback port 8080. Forward only the API prefix.
Keep Actuator private. Verify certificate renewal, access log privacy
and rate limits in the host configuration.

## Import and start

For a fresh installation run `docker compose run --rm backend import ALL --dry-run`.
Review [counts and safeguards](imports.md#run-a-snapshot), then run the
same command without `--dry-run`. Compare the verification report below
with provider totals, sample records and previous extents. Investigate
rejected rows and stale upstream dates separately from sync timestamps.

Enable `IMPORT_ENABLED=true` on **one** backend instance. The production
override fixes the schedule to `0 9 10 4 * *` in Europe/Vienna. Start or
recreate the backend and check the public route.

```sh
docker compose up -d --wait backend
curl -fsS http://127.0.0.1:8080/actuator/health
python3 deployment/check.py https://android.rueckgr.at/baumkataster/api/v1/ --smoke
```

There is no catch-up on restart. After a missed or failed run inspect the
[latest real runs](imports.md#initial-import) and backend logs. Wait for
active imports. Address feed or connectivity errors, preview the affected
city with e.g. `docker compose run --rm backend import WIEN --dry-run`,
then repeat without `--dry-run`. Use ALL if all cities missed the run.
Check the new audit rows and API timestamp. Avoid editing locks, deleting
audit rows or relaxing thresholds to force an import.

## Icinga and external checks

The production override enables the import health indicator. The existing
Docker probe reads Actuator every ten seconds. Six consecutive failures
after startup make the backend unhealthy for the host's Icinga check.
Confirm alert delivery and recovery in staging. No public management
endpoint or Icinga credentials in Compose are needed.

- All four cities must be enabled with trees, an extent, a current sync
  timestamp and a successful latest completed real import. Dry runs have
  no effect. Refreshes can run for up to 24 hours with a healthy previous
  snapshot. A failed real import immediately changes Actuator to HTTP 503.
- A missed import changes health at 10:09 Vienna time on the fifth.
  The deadline tracks the default schedule. A stale snapshot still serves
  API requests. A restart alone cannot repair it. After restoring an older
  database, refresh the data before waiting for container health.
- Use `deployment/check.py` via Python externally without `--smoke` for
  availability, latency and stale syncs. Set `--max-ms 3000` for the
  [rollout](rollout.md) probe. The smoke option also checks marker and detail
  consistency in all four cities, gzip, ETag/304 and the marker cap (HTTP 422).
  Track request volume, 5xx
  fraction, 429s and p95 latency at the proxy. Use the
  [benchmark](performance.md) separately from live traffic.
- Docker health cannot detect a failed host timer. Monitor the systemd
  unit and run `deployment/check-host.sh /mnt/backup/baumkataster` on the
  host with Docker access. It returns nonzero for stale or missing dumps
  and low disk space on either mount. Defaults are
  `BACKUP_MAX_MINUTES=2160` and `DISK_MAX_PERCENT=85`.

### Apache traffic during rollout

The existing combined log cannot supply request duration. To measure it
locally without duplicating personal data, add the following **alongside**
the vhost's existing access log. If logging is inherited, preserve the
existing destination explicitly before adding a vhost CustomLog. Enable
mod_setenvif and mod_log_config and validate with `apachectl configtest`.

```apache
SetEnvIf Request_URI "^/baumkataster/api/v1/" registry_api
CustomLog /var/log/apache2/baumkataster-timing.log "%{sec}t %>s %D" env=registry_api
```

The timing file contains epoch seconds, final status and duration in
microseconds. Keep it local, restrict access and configure rotation.
Pass recent records to the [traffic check](../deployment/traffic.py)
every five minutes. Include the previous file for 15 minutes after rotation.

```sh
python3 deployment/traffic.py < /var/log/apache2/baumkataster-timing.log
```

Exit codes are 0 for OK, 1 for investigation, 2 for a rollout pause and 3
for absent or malformed data. See [thresholds](rollout.md#stages-and-monitoring).
The availability check remains independent. Never send the combined log
or raw requests to an external monitoring service.

## Backups and restore drill

Mount a dedicated private volume at `/mnt/backup/baumkataster` with
support for file locks and hard links. The daily task refuses to write
to an unmounted directory. Override `BACKUP_MOUNT` in
`/etc/default/baumkataster-backup` to change the mount point.
The systemd service assumes a root-owned checkout at `/srv/baumkataster`.
Adjust `WorkingDirectory` for the actual deployment and ensure the service
account has Docker access and uses the same Compose project as the database.
Run from the checkout as the host administrator.

```sh
install -m 0644 deployment/baumkataster-backup.{service,timer} /etc/systemd/system/
systemctl daemon-reload
systemctl start baumkataster-backup.service
journalctl -u baumkataster-backup.service -n 20
systemctl enable --now baumkataster-backup.timer
systemctl list-timers baumkataster-backup.timer
```

The persistent timer runs daily at 03:17 Vienna time and catches up after
downtime. Each successful job retains the newest dump on seven distinct UTC
dates, plus one each from the previous ISO week, calendar month and year
when available. Overlapping periods reuse a snapshot if no additional day
is available. Only completed `baumkataster-YYYYMMDDTHHMMSSZ.dump` files
in that directory are rotated. Keep pre-upgrade copies outside this set.

The dump includes the application schema, sequences and Flyway history.
The database image and bootstrap script supply PostGIS and the login.
The backup script publishes the file after pg_dump and a full archive
read succeed. Protect the volume and keep an encrypted off-host copy.
For a drill with no concurrent imports or migrations,
stop on any error and compare reports from the same data snapshot.

```sh
set -e
umask 077
reports=$(mktemp -d)
docker compose exec -T database psql -X -U baumkataster -d baumkataster \
  -v ON_ERROR_STOP=1 < deployment/verify.sql > "$reports/source"
archive=$(deployment/backup.sh /mnt/backup/baumkataster)
deployment/restore-test.sh < "$archive" > "$reports/restored"
diff -u "$reports/source" "$reports/restored"
```

Only restore trusted archives. The drill creates a random Compose project,
starts only its database and removes its temporary volume on exit. Review
Flyway versions and checksums, identity sequences, tree ID mappings, spatial
samples, counts, rejection totals and import history. A failed latest
import raises a coverage error even if the archive restored successfully.

## Application rollback

Stop new imports. Compare installed migrations against the previous release.
If the old binary supports this schema and data, set the previous tested
digest in `.env`, keep both import switches off and run
`docker compose up -d --no-deps --wait backend`. Verify health, API and data
before resuming traffic and scheduling. Flyway does not undo migrations.
For incompatible schemas prefer a forward fix or recover the matching
database with explicit approval for any loss of newer writes.

## Database recovery

1. Stop writers and scheduled jobs. Preserve the damaged volume, current
   logs and a final dump if possible. Determine which imports will be lost.
   Validate the chosen archive with the isolated drill.
2. Use a fresh project name on a recovery host with the matching configuration,
   image and both import switches off. Check the volume is new. Start only
   the database. The commands below target that new project exclusively.

```sh
set -e
export COMPOSE_PROJECT_NAME="baum-recovery-$(openssl rand -hex 6)"
docker compose up -d --wait database
docker compose exec -T database psql -X -U postgres -d baumkataster \
  -c 'DROP SCHEMA baumkataster RESTRICT'
docker compose exec -T database pg_restore -U postgres -d baumkataster \
  --single-transaction < "$archive"
docker compose exec -T database psql -X -U baumkataster -d baumkataster \
  -v ON_ERROR_STOP=1 < deployment/verify.sql
```

3. Compare the report with the saved baseline. Start the compatible backend
   after any necessary catch-up imports with `docker compose up -d --wait backend`.
   Verify local health, Flyway and samples. Persist the recovery project
   name in its private configuration. Switch the proxy only after verification.
   Repeat the public checks, resume backups and enable just one scheduler.
   Keep the old volume isolated until recovery is accepted.

## Local evidence on 2026-12-26

With backend source at `1951da3`, a PostgreSQL 19 / PostGIS 3.7 dump
restored into a fresh volume. Reports matched including Flyway V1–V4,
seven audit rows and all ID mappings. The latest real imports on December
25 UTC had zero rejected rows. The Android HTTP test fetched each sample.

| City | Trees | Viewport hits | Sample ID |
| --- | ---: | ---: | ---: |
| Graz | 22,091 | 121 | 336 |
| Innsbruck | 13,656 | 219 | 22,278 |
| Linz | 27,004 | 143 | 35,959 |
| Wien | 234,071 | 41 | 72,300 |

All nine synthetic benchmark cases passed (dense p95 18.28 ms, revalidation
p95 6.09 ms). The hosted debug URL passed the smoke check and reported
December 26 syncs. Innsbruck and Linz reported source dates of January 14
and July 1 respectively. Confirm upstream currency before release. Production
image identity, proxy configuration, backup retention, restore and live
alerts still need operator verification.
