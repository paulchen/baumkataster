# Baumkataster release record · 1.0.0

**Status on 2026-12-26 · Preparing for internal testing.** No public tag
or server deployment is part of this change. GitHub Releases exposes a
published APK to everyone at once. Stage access before tagging, then delay
wider announcements while observing the public version.

## Evidence and outstanding checks

| Item | Recorded result or evidence still needed |
| --- | --- |
| App | `at.rueckgr.android.baumkataster`, planned `android-v1.0.0`, code 1000000. Record final commit, Actions run, public APK SHA-256, permanent signing certificate fingerprint and archived R8 mapping. |
| Candidate | Local optimized APK and AAB, 38 default Android tests, two local registry tests and instrumentation compilation passed. Both lint tasks reported 0 errors and 24 warnings. Native checks passed on all four ABIs. Five packaged notices matched the source texts. |
| Devices | [Earlier API 23 and 36 jobs](https://github.com/paulchen/baumkataster/actions/runs/51981696496) succeeded, including the disposable-key upgrade job. The API 23 report showed one pass in 11.467 s. Repeat on the candidate and record screenshot review and [physical acceptance](android-release.md#manual-acceptance-record) separately. |
| Backend | Manual Debian Compose deployment, Apache, HTTPS. Wait for the merge to master and successful image publication. Record old and new **repository digests**, their revisions and deployment time using [image selection](operations.md#select-a-build). No tested production digest recorded yet. |
| Database | Expected Flyway V1–V5. V5 updates the Innsbruck licence without reimporting trees. Record live history and checksums from [verify.sql](../deployment/verify.sql), rejected row review, scheduler and source comparison. |
| Recovery | [Local restore evidence](operations.md#local-evidence-on-2026-12-26) matched. Record production backup timestamp and checksum, isolated restore date, comparison result, recovery duration and last known good image before rollout. Keep dumps and detailed reports private. |
| Monitoring | Paul Staroch owns release decisions and monitoring. Icinga monitors Docker on the host. Record alert delivery and recovery times for health, external availability, backups and disk. |
| Support | Paul Staroch, [GitHub Issues](https://github.com/paulchen/baumkataster/issues), private contact in the [policy](../PRIVACY.md). Review [publication checks](publication.md), including attribution and source obligations. Play remains deferred. |

### Private build and rehearsal · 2026-12-26

The local trial APK was signed with a disposable key. Signature schemes
v1, v2 and v3 verified. Its SHA-256 was
`9a5af469aa47172bc76490f3f870d9b3b67e5d428d1e749ee48c58acfdbd6567`.
Rebuilding with a new key changes this value. This checksum applies only
to the test APK. The seven-day trial starts when testers receive it.

All 41 backend tests and 13 deployment tests passed. Apache accepted the
[optional timing log](operations.md#apache-traffic-during-rollout) in a
local configuration test. Screenshot capture and release note assembly
were checked with simulated ADB and GitHub CLI responses. Confirm both
on the runner. A development V4 backup restored with an
identical verification report. In a separate Compose project on loopback,
the candidate JAR migrated a copy to V5 with imports disabled. The smoke
checks passed. A V5 dump restored into a second empty volume with an
identical report, including Flyway checksums, tree IDs, spatial samples
and import history. Stopping the candidate caused the next probe to fail
with connection refused. Restarting the previous local backend image
(`f5a991b2e787`) against that V5 copy restored health and all four sample
checks. The temporary projects and volumes were removed. Repeat with
the actual production image pair and a production backup.

### Production observations

On 2026-12-26 the public API reported four December 26 synchronizations.
The sample check below returned 41 Wien, 121 Graz, 143 Linz and 219 Innsbruck
markers. One detail in each matched its marker ID, city and coordinates.
Individual requests in this run took 57–133 ms including connections. An
earlier municipality request took 1,646 ms. These are spot checks. Gzip,
ETag revalidation (304) and the large viewport limit (422) passed.
Import timestamps alone cannot establish source currency or rejected counts.

## Stages and monitoring

1. **Service readiness.** Follow [backend operations](operations.md) for
   image selection, configuration, single scheduler, backup, restore drill
   and HTTPS checks. Record the previous working configuration. Confirm
   alert delivery using a disposable staging instance and check recovery
   after restoring normal state. Never simulate an outage on the public API.
2. **Private testing for seven days.** Use a clean test device with the
   [disposable-key candidate](android-release.md#private-test-apk).
   Run the [device matrix](android-release.md#device-checks), including the
   denial and approximate location paths, dense maps, rotation, offline retry,
   accessibility, all five tile styles and an upgrade. Obtain explicit test
   feedback on each supported form factor. An empty issue tracker cannot
   establish success. Record the start and end of the observation period.
3. **Public GitHub release.** After acceptance use the
   [tag procedure](android-release.md#publish-a-version). Verify the download
   on a clean device and compare the certificate and version. Check again
   after one hour, 24 hours and daily for seven days before wider promotion.
4. **Close.** Record the release URL, times, evidence above, incidents,
   decisions and outstanding owners here. Keep support and monitoring active.

Run the lightweight check every five minutes from outside the Docker host.
Use the [local timing report](operations.md#apache-traffic-during-rollout)
for aggregate API latency and errors once the host is configured.
Run the smoke check at deployment, before tagging, after an update or
rollback and daily during observation. The optional time limit applies to
each request including TLS. Both commands return nonzero on failure.

```sh
base=https://android.rueckgr.at/baumkataster/api/v1/
python3 deployment/check.py "$base" --max-ms 3000
python3 deployment/check.py "$base" --smoke --max-ms 3000
```

Suggested initial pause thresholds for low traffic follow. Review them after
the first observation period. Record times, versions and aggregate counts
without personal locations.

| Signal | Pause condition and response |
| --- | --- |
| App | Any reproducible crash, unusable map, incorrect data association, privacy defect, failed install or update. Review tester reports and Issues daily. There is no automatic client telemetry. |
| Registry | Two consecutive failed five-minute probes, or any confirmed wrong detail, missing city or broken cache response. Review proxy status and duration totals over 15 minutes. Investigate sustained 429s, 5xx ≥ 1% or p95 above 3 s with ≥ 100 requests. At lower volume inspect each failure and repeat the probe. |
| Tiles | Repeated missing imagery on two networks, a missing credit, HTTP 403/429 or provider warning. Stop promotion, verify provider terms, cache and request identity. Try another style manually and contact the provider before increasing load. The API proxy cannot see direct tile traffic. |
| Data and recovery | Any failed or overdue real import, unhealthy container, stale backup, disk alert, failed drill or unexplained source regression. Check [import history](imports.md#initial-import), the source date and upstream distribution separately. Follow [monitoring](operations.md) and rerun only affected imports. |

### Regression rehearsals

Before the public tag, record operator, date, starting version, time to
detect, action and time to recover for each drill. Resume only after the
failing case and both probes pass, the cause is understood and the owner
accepts the result. Restart observation after a material fix.

- **App** · On a disposable device, disable networking, change the view and
  open details. Restore connectivity, retry and confirm the current view.
  Rehearse a corrected build with a higher version code and the same test
  key. In a real incident pause promotion, warn users on the release page
  and in Issues, and withdraw a harmful download if authorized. Preserve
  the original tag and mapping. Deliver a higher-version fix signed by the
  permanent key. Removing an asset cannot recall installed copies.
- **Backend** · On an isolated stack, check both probes, stop the test
  backend and confirm failure detection. Restore the previous compatible
  digest with imports disabled using [application rollback](operations.md#application-rollback).
  Verify the probes, health and four samples. Resume one scheduler. For
  incompatible migrations use a forward fix or the separate
  [database recovery procedure](operations.md#database-recovery) with
  approval for any loss of newer writes. Log the outcome before proceeding.

## Legacy retirement

On 2026-12-26 Paul Staroch confirmed that the PHP XML service was already
undeployed and requested source removal. The original Android app never
shipped. There is no running legacy service to maintain in parallel or
known client requiring an additional support period. The Kotlin JSON API
and its importer are the supported path. No replacement XML route is added.

The last pre-removal source is [available in Git](https://github.com/paulchen/baumkataster/tree/a8db567d3d0c31f1ae89327194846ceb0d6bc33a/web).
Git history does not preserve private host configuration or database contents.
No host data, jobs or credentials were changed. If residual cron entries,
credentials, backups or external consumers surface, record ownership and
notify affected parties privately. Agree a recovery window, archive and
test any necessary restore in isolation, then obtain approval before removing
remaining server resources. Never commit private archives.
