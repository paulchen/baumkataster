# Import operations

## Run a snapshot

The CLI uses the backend image in one-shot mode. It starts neither the web
server nor the schedule. Compose starts the database if needed. Use the local
build commands in the [README](../README.md) until the selected GHCR image
includes the importer. With a published image, run one of these commands.

```sh
docker compose run --rm backend import WIEN --dry-run
docker compose run --rm backend import WIEN
docker compose run --rm backend import ALL
```

`ALL` processes enabled sources independently. Currently only `WIEN` is
enabled. Each command downloads a new snapshot. A dry run still applies
pending Flyway migrations and writes an audit row, but leaves trees, extent
and the last successful import timestamp unchanged. Its counts are projections.
Invalid arguments, unknown or disabled sources and failed imports return
a nonzero exit status.

Inspect the most recent runs with the following command.

```sh
docker compose exec database psql -U postgres -d baumkataster -c "
  SELECT id, source_id, dry_run, status, finished_at - started_at AS duration,
         received_count, rejected_count, inserted_count, updated_count,
         removed_count, error_details
  FROM baumkataster.import_run ORDER BY id DESC LIMIT 10;"
```

## Monthly schedule

Set `IMPORT_ENABLED=true` in the Compose .env file and recreate the backend
using the desired image source. The scheduled job runs all enabled sources.
The default Spring expression `IMPORT_CRON="0 9 10 4 * *"` adds a seconds
field to the legacy system cron entry. It runs on the fourth day of every
month at 10:09 in `IMPORT_TIMEZONE=Europe/Vienna`, including daylight saving
time. The service must be running at that time. Missed runs are not replayed.
Run one scheduler instance. The existing PHP cron job is independent.

## Source and normalization

Datenquelle: Stadt Wien – [data.wien.gv.at](https://data.wien.gv.at/).
[City usage terms](https://digitales.wien.gv.at/ogd-nutzungsbedingungen/) and
[CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).

The WFS endpoint for `ogdwien:BAUMKATOGD` is stored in
`baumkataster.data_source.source_url`. Each page is downloaded to a temporary
file before streaming GeoJSON into batches of 500 rows. The importer retries
transient HTTP errors with backoff. It sorts by OBJECTID for paging and uses
BAUM_ID for municipal identity. OBJECTID is excluded from raw properties so
renumbering alone does not update trees.

The normalized data uses longitude and latitude in EPSG:4326. Height and
crown class text provide metre ranges. An open-ended class retains the lower
boundary and a null upper bound. Zero planting years and circumferences become
null. Positive reported measurements are retained even if unusually large.
The source properties in raw_data preserve the original text and class codes.

## Synchronization and safeguards

- A per-source PostgreSQL session lock prevents concurrent imports. A later
  run holding the lock marks an interrupted run as failed.
- Records stage in a session-local temporary table. Empty, malformed,
  duplicate or inconsistent snapshots abort before synchronization. A
  record with an invalid point retains its ID in staging to protect any
  previously imported tree from deletion.
- `IMPORT_VIENNA_PAGE_SIZE` defaults to 30000. The WFS page counts, total
  count and ascending order must agree. Offset paging cannot guarantee a
  consistent snapshot if the municipality replaces data during a download.
- `IMPORT_MAX_REJECTION_FRACTION` defaults to 0.01 and
  `IMPORT_MAX_REMOVAL_FRACTION` to 0.10. Exceeding either limit fails the
  run. Investigate the source and import history before changing these
  fractions. Removal checks compare missing IDs with the previous city total.
- Successful writes update changed trees, insert new ones and remove missing
  IDs for that city in one transaction with the source metadata and audit
  result. Existing trees retain their IDs. Unchanged rows retain updated_at.
  A failed synchronization rolls back and records the error separately.
