# Import operations

## Initial import

After Flyway finishes and the web server is ready, the backend checks each
enabled municipality in the background. It imports a city only if it has no
trees and `last_successful_import_at` is null. A new database loads all four
cities. An upgrade from a Vienna-only installation can populate the other
three without refreshing Vienna.

Each city commits independently. The server stays available if a download
fails. On the next startup it retries cities still missing data. A city with
an active import is skipped. Dry runs leave the city eligible for its first
real import. Set `IMPORT_INITIAL_ENABLED=false` to skip this startup check.
The [monthly schedule](#monthly-schedule) has its own setting.

`docker compose up --wait` checks service health. To see which cities have
finished, inspect the latest real import for each enabled source.

```sh
docker compose exec database psql -U postgres -d baumkataster -c "
  SELECT d.id, d.last_successful_import_at, r.status, r.error_details
  FROM baumkataster.data_source d
  LEFT JOIN LATERAL (
    SELECT status, error_details FROM baumkataster.import_run
    WHERE source_id = d.id AND NOT dry_run ORDER BY id DESC LIMIT 1
  ) r ON true
  WHERE d.enabled ORDER BY d.id;"
```

## Run a snapshot

The CLI uses the backend image in one-shot mode. It skips the web server,
initial import and schedule. Compose starts the database if needed. Use the local
build commands in the [README](../README.md) until the selected GHCR image
includes the importer. With a published image, run one of these commands.

```sh
docker compose run --rm backend import ALL --dry-run
docker compose run --rm backend import WIEN
docker compose run --rm backend import GRAZ
docker compose run --rm backend import LINZ
docker compose run --rm backend import INNSBRUCK
docker compose run --rm backend import ALL
```

`ALL` processes enabled municipalities independently. If one fails, later
cities still run and successful changes remain committed. Each command
downloads a new snapshot. A dry run applies pending Flyway migrations and
writes audit rows. Trees, extents, source dates and last successful import
timestamps stay unchanged. Counts on dry runs are projections.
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
Run one scheduler instance. The PHP service has been retired.

## Municipal sources

See the [publication review](publication.md#data-and-map-review--2026-12-26)
for current evidence, contacts and outstanding attribution questions.

All locations use WGS84 longitude then latitude. The application normalizes
names, measurements and dates. Height and crown diameter use metres and trunk
circumference uses centimetres. Single values fill both range endpoints with
the same decimal. See `data_source.measurements_estimated` for Graz.
The source date is the Linz export date or the Innsbruck distribution
modification date. Vienna and Graz provide no equivalent date in the responses
used here. `last_successful_import_at` records when this installation synchronized.

### Vienna

Datenquelle: Stadt Wien – [data.wien.gv.at](https://data.wien.gv.at/).
[City usage terms](https://digitales.wien.gv.at/ogd-nutzungsbedingungen/) and
[CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).

The WFS endpoint for `ogdwien:BAUMKATOGD` is stored in
`baumkataster.data_source.source_url`. Each page is downloaded to a temporary
file before streaming GeoJSON into batches of 500 rows. The importer retries
transient HTTP errors with backoff. It sorts by OBJECTID for paging and uses
BAUM_ID for municipal identity. OBJECTID is excluded from raw properties so
renumbering alone does not update trees.

Height and
crown class text provide metre ranges. An open-ended class retains the lower
boundary and a null upper bound. Zero planting years and circumferences become
null. Positive reported measurements are retained even if unusually large.
The source properties in raw_data preserve the original text and class codes.

### Graz

[Stadt Graz – Stadtvermessung, Holding Graz](https://www.data.gv.at/datasets/cb3fb7aa-4b79-41b1-aeb9-cd60d575fe92)
lists the dataset under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).
The catalogue query link resolved to a borehole layer during verification.
The importer uses the [Graz OGD tree layer 15](https://geodaten.graz.at/arcgis/rest/services/OGD/OGD_WFS/MapServer/15).
The release owner applies CC BY 4.0 to this layer. Height and crown diameter
are interpreted as metres and circumference as centimetres. These units are
plausible from the stored values and remain unconfirmed by Graz. Keep the
estimate flag visible.

The importer checks the count and requests ordered ArcGIS pages of up to
1,000 features. Repeated IDs, inconsistent transfer limits and ArcGIS error
responses abort the run. `OBJEKT_ID` is unique in the checked export. Stability
across a municipal rebuild is unconfirmed. Patron names are excluded from storage.

### Linz

[Stadt Linz – data.linz.gv.at](https://www.data.gv.at/datasets/f660cf3f-afa9-4816-aafb-0098a36ca57d)
publishes the [current CSV](https://data.linz.gv.at/katalog/umwelt/baumkataster/Baumkataster.csv)
under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).
The semicolon-delimited UTF-8 file is mapped by header. `DatumExport` must be
consistent across rows and is excluded from tree change detection. Missing,
negative and zero measurements become null. Tree numbers retain leading zeros
and suffixes. A blank area is allowed because tree 999FL has none across
the January, April, June and July 2026 exports.

### Innsbruck

[Stadt Innsbruck – Amt für Grünanlagen](https://www.data.gv.at/datasets/df4cc7ae-ead7-49aa-bcb8-b018f169162d)
lists the registry under CC BY without a version in the distribution metadata.
The release owner specified [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).
Flyway V5 updates the version shown in the API and app.
The [other catalogue entry](https://www.data.gv.at/datasets/920056c2-fd27-4616-8758-d55d658d2c04)
provides a map and catalogue metadata rather than downloadable records.

The importer resolves the most recently modified CSV or XLSX distribution
from the catalogue on every run. Only data store URLs on the catalogue origin
are accepted. The January 2026 file labelled CSV is actually a workbook.
Apache POI reads its sparse cells by column reference and converts Excel
serial dates. The alternative parser accepts UTF-8 semicolon CSV. Encoding
repair is limited to reversible Windows-1252 misinterpretations of UTF-8.
The sequential `OBJECTID` is excluded. No size measurements are supplied.

### Local identifiers

Linz uses area and tree number. Innsbruck uses site and tree number.
Both prefix the site with its length to keep the components unambiguous.
Rows with the same pair are ranked by descending longitude then latitude
to keep IDs independent of file order and small coordinate corrections.
The first keeps the base ID and additional rows get a numbered prefix.
A tie at the same coordinates or a missing location within a duplicate
group fails the snapshot. Changes to group membership or coordinate ordering
can reassign IDs. The pairs are municipal labels, not guaranteed lifetime IDs.

## Synchronization and safeguards

- V4 enables the three additional sources. Use `data_source.enabled`
  to select municipalities independently.
- Initial minimum counts are 15,000 for Graz, 20,000 for Linz and 10,000 for
  Innsbruck. File feeds lack an independent count. These conservative floors
  and the existing removal threshold help detect truncated exports, but
  cannot detect every missing row. Linz and Innsbruck buffer their normalized
  rows to distinguish collisions before staging.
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
