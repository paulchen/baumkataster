# API performance and load testing

## Run the benchmark

From the repository root, with Docker Compose, Bash, OpenSSL and Python 3 installed, run

```sh
backend/benchmark/run.sh
```

The script builds the local backend and starts a separate Compose project
with a random loopback port, generated credentials and a disposable PostGIS
volume. Both import modes are off. It ignores the regular Compose `.env`,
inserts 300,000 synthetic trees, runs `ANALYZE`, exercises all four routes
and removes its containers, volume and image on exit. Run the wrapper
instead of loading `seed.sql` into a working database.

Four clients use persistent HTTP connections with gzip enabled. For each
case, each client sends five warm-up requests followed by 25 measured
requests. The script checks each status, validates each distinct response
body after timing the scenario and reports
median and 95th percentile latency over 100 requests plus average body
bytes on the wire. Timing includes reading the entire body. It excludes
JSON parsing, rendering, TLS and mobile network latency.

To save the same reports locally, pass output paths relative to the repository
root or use absolute paths. The script replaces the JSON file and appends
to the Markdown file. Without these flags it prints only the console report.

```sh
backend/benchmark/run.sh --json /tmp/benchmark.json --summary /tmp/benchmark.md
```

## GitHub Actions

The [Backend benchmark workflow](../.github/workflows/backend-benchmark.yml)
runs weekly on Monday at 04:17 UTC and supports manual runs. Pushes and pull
requests leave it idle. It builds an isolated image without publishing it.

GitHub requires the workflow file on the default branch for both
[scheduled](https://docs.github.com/en/actions/reference/workflows-and-actions/events-that-trigger-workflows#schedule)
and [manual](https://docs.github.com/en/actions/reference/workflows-and-actions/events-that-trigger-workflows#workflow_dispatch)
runs. Scheduled runs use that branch's latest commit. Include the backend and
benchmark scripts when merging the workflow. For a manual run, open
**Actions → Backend benchmark → Run workflow** and select a branch containing
the benchmark.

Successful runs show the nine scenarios in the job summary. Under
**Artifacts**, download **backend-benchmark** for `benchmark.json`.
The workflow requests 90 days of retention. The versioned JSON includes
the completion time, workload settings and each scenario's HTTP status,
request count, latency percentiles in milliseconds and mean response body
size in bytes. GitHub supplies the commit SHA, ref, run ID and attempt
number. Those fields are null outside Actions unless explicitly set.

Unexpected HTTP statuses, missing fixture data, malformed JSON and failed
ETag revalidation fail the job. Latencies and body sizes are informational.
Compare several runs with the same workload before investigating a trend,
as runner performance varies. The workflow tests the checks and report
format before starting Docker. To run just those tests locally, use

```sh
python3 -B -m unittest discover -s backend/benchmark
```

## Example results

These are single local runs with the production Spring profile on an
eight-CPU host. Both builds used the same seeded distribution, including
240,000 trees around Vienna. M3a was commit `cb10237`. The two additional
M3b cases measure changing oversized boxes and conditional requests.

| Request | M3a median / p95 (ms) | M3b median / p95 (ms) | M3a → M3b body (bytes) |
| --- | ---: | ---: | ---: |
| Moving viewport | 4.79 / 7.50 | 6.04 / 8.48 | 20,312 → 3,614 |
| Repeated viewport, 191 trees | 3.98 / 5.48 | 3.60 / 5.38 | 24,699 → 4,340 |
| Repeated dense view, 4,455 trees | 22.88 / 32.03 | 14.72 / 17.04 | 576,388 → 95,479 |
| Repeated oversized view, HTTP 422 | 324.75 / 404.44 | 2.59 / 3.44 | 128 → 128 |
| Tree details | 2.01 / 2.85 | 2.43 / 3.88 | 382 → 382 |
| Municipality list | 2.61 / 4.00 | 2.46 / 3.91 | 1,335 → 1,335 |
| One municipality | 2.10 / 3.46 | 2.26 / 3.68 | 328 → 328 |
| Moving oversized view, HTTP 422 | — | 19.54 / 25.72 | 128 |
| Revalidated dense view, HTTP 304 | — | 1.63 / 2.40 | 0 |

Repeated views benefit from the server cache. A new viewport pays for
a snapshot check, a spatial query, serialization and compression. On
loopback the moving viewport took about 1.3 ms more at the median while
transferring about 82% fewer bytes. Re-run these tests on the deployment
host before setting performance targets. Actual tree density varies by
neighbourhood and the generated data uses a uniform distribution.

## Query and cache behaviour

- The marker query uses `ST_Intersects` with the existing GiST index.
  The inner query stops after `API_MAX_MARKERS + 1` matching rows before
  ordering by ID. The API rejects any result containing the extra row.
  This preserves complete, sorted responses for valid viewports.
- The default of 5,000 accommodates the dense benchmark viewport in
  about 95 KB with gzip. Set `API_MAX_MARKERS` to an integer from 1 to
  10,000 and recreate the backend to change it. The upper bound limits
  per-request work. Evaluate Android rendering cost before raising it.
- Each backend keeps a Caffeine cache of serialized marker responses.
  The cache uses a 16 MiB weight budget based on JSON bytes plus 1 KiB
  per entry. Actual JVM heap usage can vary. Empty views and oversized
  results count toward the budget too. Entries
  expire one minute after creation.
- The key includes the exact numeric bounds, enabled municipality IDs
  and their last successful import timestamps. The server reads these
  from PostgreSQL on each map request. Successful imports, including
  separate CLI jobs, change the key atomically with the tree data.
  Dry runs and failed imports leave it unchanged. The cache is bypassed
  until an enabled city has a successful import. Manual SQL edits to
  trees alone can remain invisible in cached views for up to one minute.
- Tree details and municipality metadata are queried directly. All four
  routes support [HTTP revalidation](api.md#reusing-responses).
