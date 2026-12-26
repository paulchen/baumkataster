# Baumkataster M7 · Production release and migration

M7 prepares the Kotlin backend and Android app for public distribution. The
goal is to release a signed app backed by current data for all four cities,
with monitoring and a tested recovery plan.

The task numbers below follow the [M4–M7 checklist](modernization-m4-m7.md#m7--production-release-and-migration).
The [recommended implementation order](#recommended-implementation-order)
groups the work into four changes that can be reviewed and committed separately.

## M7A · Backend production readiness

### Existing foundation

- [Docker Compose](../compose.yaml) with PostgreSQL 19, PostGIS 3.7 and persistent storage.
- [Flyway migrations](foundation.md#storage-and-migrations), [import validation and safeguards](imports.md).
- An Actuator health endpoint and structured production logs.
- GitHub Actions for [backend builds and integration tests](../.github/workflows/backend.yml)
  and [performance benchmarks](../.github/workflows/backend-benchmark.yml).
- Publication of backend images to GitHub Container Registry (GHCR) from
  the default branch. The current workflow builds other branches without
  publishing their images.

### Remaining work

| Task | Work to complete |
| --- | --- |
| M7.1 · Release decisions | Confirm the API hostname, hosting, reverse proxy, map providers, distribution channels and release owner. Resolve the licensing questions below. |
| M7.2 · Production deployment | Configure Compose, persistent storage, credentials, HTTPS and routing. Decide which Swagger and Actuator routes to expose. Verify the intended GHCR image exists and pin a tested commit tag or digest. |
| M7.3 · Backup and recovery | Schedule PostgreSQL backups, define retention and restore a backup in isolation. Verify Flyway history, tree IDs, spatial queries and import metadata. Document application rollback and database recovery separately. |
| M7.4 · Scheduled imports | Validate coverage, sample records and rejected rows for Wien, Graz, Linz and Innsbruck. Enable monthly imports on one scheduler instance and document how to recover a missed or failed run. |
| M7.5 · Monitoring and testing | Monitor availability, error rates, latency, disk usage, backups and import freshness. Alert on stale data even when health is green. Review log retention, run the [benchmark](performance.md) and verify compression, cache revalidation and request limits through the proxy. |

The [example configuration](../.env.example) disables scheduled imports by
default. Set `IMPORT_ENABLED=true` on the scheduler instance and verify
`0 9 10 4 * *` in `Europe/Vienna`. This runs on the fourth day of each month
at 10:09 local time.

### API endpoint

The [Android build configuration](../BaumkatasterWien/app/build.gradle.kts)
currently points debug builds at `https://android.rueckgr.at/baumkataster/api/v1/`.
Release builds require an explicit `registryReleaseUrl` Gradle property with
an HTTPS URL ending in `/api/v1/`.

The debug URL is the confirmed production endpoint. Both optional
integration tests use loopback with `TEST_LOCAL_REGISTRY=true`. See the
[Android guide](../BaumkatasterWien/README.md#choose-the-debug-service)
and [backend operations guide](operations.md) for deployment, recovery,
Icinga health checks and local verification results.

### Data licences and map providers

Paul Staroch specifies CC BY 4.0 for Graz and Innsbruck. The Graz
measurement units remain inferred. See the [provider and licence review](publication.md)
for the catalogue discrepancy, credits and tile demand estimate.

## M7B · Android release readiness

| Task | Work to complete |
| --- | --- |
| M7.6 · Device testing | Cover minimum API 23 and target API 36, phones, tablets, emulators and physical devices. Test dense maps, memory use, poor connectivity, approximate and denied location, TalkBack, rotation and process recreation. Run unit tests, lint and connected UI tests. |
| M7.7 · First-release signing | Confirm the application ID, version code, signing owner and credential storage. Verify a clean install and a signed upgrade between two internal builds. Test the optimized release against production HTTPS with all map styles and native MapLibre libraries. |
| M7.8 · Distribution | Build and verify signed APKs or Android App Bundles for the chosen channels. Review publication requirements, permission explanations, privacy disclosures and third-party notices. Prepare screenshots, release notes, support information and an internal test release. |

The original Android app was never distributed. There is no published signing
lineage to preserve. The [M7B configuration](android-release.md) uses application ID
`at.rueckgr.android.baumkataster`. Tag `android-v1.0.0` selects version code
`1000000` and version name `1.0.0`. Keep keys and credentials outside Git.

### Engineering status

[Android CI](../.github/workflows/android.yml) builds optimized artifacts,
verifies native libraries, runs connected tests and publishes signed APKs
from version tags. Physical acceptance and permanent signing remain open.

## M7C · Publication preparation

The [publication checklist](publication.md) covers M7.1 and M7.8, including
the [privacy policy](../PRIVACY.md), notices, listing text, screenshots
and the [private test APK](android-release.md#private-test-apk).
Review captured images and verify the public links on master before tagging.

## M7D · Deployment and rollout

See the [rollout record](rollout.md) for staged acceptance, failure drills,
observations and remaining production evidence.

| Task | Work to complete |
| --- | --- |
| M7.9 · Parallel operation | Skipped. The legacy app never shipped and the PHP service was already offline. |
| M7.10 · Staged rollout | Run the seven-day private trial, monitor the release and rehearse app recovery. The isolated backend rollback passed locally. |
| M7.11 · Legacy retirement | Removed the retired PHP endpoint, schema and import scripts with owner approval. No server resources changed. |
| M7.12 · Release documentation | Record the app version, image digest, migration versions, deployment and rollback procedures, restore evidence, monitoring owner and outstanding support obligations. |

## Release decisions

- **Hosting** — Hetzner root server, Debian, Docker Compose and Apache at `android.rueckgr.at`.
  Nginx is a possible future replacement.
- **Deployment** — Continue manual backend updates. Switch from local builds
  to a tested GHCR digest after merging modernization into master. Keep
  publication restricted to the default branch.
- **Operations** — Icinga monitors Docker health. The backend checks all
  four imports. Daily PostgreSQL backups go to a configurable mounted
  volume at `/mnt/backup/baumkataster`. Keep seven daily snapshots plus
  one from the preceding week, month and year.
- **Android** — [Publish signed APKs on GitHub](android-release.md) from
  version tags using the owner's permanent app signing key. Defer Google
  Play. When enrolling later, provide that same key to Play App Signing
  and register a separate upload key for bundles.
- **Maps** — Expect low usage and retain OSM and basemap.at for now.
  Verify attribution, caching and observed tile demand before rollout.
- **Privacy and support** — Publish the policy in this GitHub repository.
  Paul Staroch handles private requests at android@rueckgr.at and general
  support through GitHub Issues.
- **Rollout** — Paul monitors a seven-day private trial using a disposable
  signing key before the public GitHub tag.

## Recommended implementation order

| Phase | Deliverable | Checklist coverage |
| --- | --- | --- |
| M7A · Production infrastructure | Deployment configuration, backups, monitoring and import scheduling | M7.1–M7.5 |
| M7B · Android release engineering | Signing, optimization, versioning, testing and CI | M7.6–M7.7 |
| M7C · Publication preparation | Licensing, privacy policy, screenshots and distribution metadata | M7.1 and M7.8 |
| M7D · Deployment and rollout | Production verification, staged release and the legacy retirement decision | M7.9–M7.12 |

**Completion criteria** — Demonstrate a working signed upgrade, current
production data for all four cities, functioning alerts and a successful
backup restore. Record the legacy service decision and track any remaining
support work until it is complete.
