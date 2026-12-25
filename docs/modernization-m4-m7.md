# Baumkataster modernization · M4–M7

**M4 through M6 implementation on the `modernization` branch.** See the [Android guide](../BaumkatasterWien/README.md) for the toolchain, build, smoke tests and release prerequisites. Keep the existing PHP service and its import job unchanged. The owner confirmed that the legacy Android app was never distributed.

| Milestone | Deliverable | Completion check |
| --- | --- | --- |
| M4 · Android foundation | Kotlin, Compose, API client and CI | A clean checkout builds and displays live municipality data |
| M5 · OpenStreetMap | MapLibre map, location and tree markers | All four cities work without a Google Maps key |
| M6 · Application and UI | Tree details, navigation, attribution and accessibility | A user can find and inspect a tree even with location denied |
| M7 · Release and migration | Production deployment, Android rollout and legacy retirement | The release is monitored, recovery has been rehearsed and legacy traffic has been addressed |

This is a portable checklist. Mark tasks complete as you go and record decisions and test evidence in the repository. The numbered tasks describe the planned scope. The optional backlog at the end can wait.

## Resume on another machine

**Baseline** · [paulchen/baumkataster](https://github.com/paulchen/baumkataster) · branch [modernization](https://github.com/paulchen/baumkataster/tree/modernization) · [commit de48ba8](https://github.com/paulchen/baumkataster/commit/de48ba821bc417b6126662e71cd107f34f9fcc43)

M1 established Spring Boot, PostgreSQL/PostGIS, Flyway, Docker Compose and CI. M2 added imports for Wien, Graz, Linz and Innsbruck. M3 delivered the read-only JSON API, caching, OpenAPI and benchmarks. The Android project is in `BaumkatasterWien/`. For the legacy source use the baseline commit. The Kotlin service is in `backend/` and the PHP service is in `web/`.

### 1. Get the code

For a fresh checkout with Git and a POSIX shell, run

```sh
git clone --branch modernization https://github.com/paulchen/baumkataster.git
cd baumkataster
git status -sb
git log -1 --oneline
git merge-base --is-ancestor de48ba821bc417b6126662e71cd107f34f9fcc43 HEAD
```

The last command exits successfully if this checkout includes the handoff commit. A newer branch tip is fine. The baseline predates the M4 changes. Check for `BaumkatasterWien/build.gradle.kts` before following the new build instructions. Uncommitted work must be transferred separately. For an existing clone, inspect local changes before switching branches or pulling.

### 2. Start the Kotlin backend

Install Docker with Compose and BuildKit, OpenSSL and curl. From the repository root, create local credentials for a **new database volume** and build the checked-out backend.

```sh
if [ ! -e .env ]; then
  (umask 077
   printf 'POSTGRES_PASSWORD=%s\nDB_PASSWORD=%s\n' "$(openssl rand -hex 32)" "$(openssl rand -hex 32)" > .env)
fi
docker compose -f compose.yaml -f compose.local.yaml up -d --wait --build
curl -fsS http://127.0.0.1:8080/actuator/health
curl -fsS http://127.0.0.1:8080/api/v1/municipalities
curl -fsS 'http://127.0.0.1:8080/api/v1/trees?bbox=16.369,48.207,16.377,48.211'
```

- Keep `.env` private. Reuse matching credentials for an existing volume. Git does not transfer local databases, signing keys or Android SDK paths.
- Use both Compose files during development. Plain `docker compose up` selects the published GHCR image, which can differ from this branch.
- The server checks for missing cities in the background. Health can be `UP` while the first downloads are running. Inspect `lastSuccessfulImportAt` and `extent` in the municipality response and `docker compose logs --tail 100 backend` if markers are missing.
- For a start without municipal downloads, set `IMPORT_INITIAL_ENABLED=false` before startup. The independent monthly schedule defaults to off. Use local API fixtures for offline Android tests.
- Stop the stack with `docker compose down`. Keep the named database volume. Adding `-v` deletes it.

### 3. Open the Android project

Install Android Studio, the Android SDK, platform tools and an emulator or physical test device. Open **`BaumkatasterWien/`** as an independent Gradle project. The Android and backend wrappers are separate. Both builds use JDK 25. The Android app targets Java 17 and requires Platform 36 and Build Tools 36.0.0.

For a connected test device, a development option is `adb reverse tcp:8080 tcp:8080`. Verify connectivity from the device and point the debug build at `http://127.0.0.1:8080/api/v1/` through that tunnel. Limit any HTTP exception to debug builds. Keep the release URL on HTTPS. Remove the tunnel with `adb reverse --remove tcp:8080`.

### Reference material

These links point to the handoff commit so they work outside the repository. Also check the corresponding files in your checkout for newer changes.

- [Setup and build instructions](https://github.com/paulchen/baumkataster/blob/de48ba821bc417b6126662e71cd107f34f9fcc43/README.md) and [database configuration](https://github.com/paulchen/baumkataster/blob/de48ba821bc417b6126662e71cd107f34f9fcc43/docs/foundation.md)
- [API examples and error responses](https://github.com/paulchen/baumkataster/blob/de48ba821bc417b6126662e71cd107f34f9fcc43/docs/api.md) and [local Swagger UI](http://127.0.0.1:8080/swagger-ui.html)
- [Import operations, attribution and data caveats](https://github.com/paulchen/baumkataster/blob/de48ba821bc417b6126662e71cd107f34f9fcc43/docs/imports.md)
- [Performance tests and benchmark workflow](https://github.com/paulchen/baumkataster/blob/de48ba821bc417b6126662e71cd107f34f9fcc43/docs/performance.md)

## M4 · Android project modernization

**Goal** — Produce a buildable Android client that can read the existing API before integrating the map.

**Implementation notes** — The [Android guide](../BaumkatasterWien/README.md#migration-decisions) records decisions against `de48ba8`. The table in M4.1 is based on code inspection. The old debug build assembled with JDK 8. The Kotlin launcher replaces the old activity, so the Google Maps dependency, manifest metadata and key resources were removed during M4. No key was revoked. No map keys were distributed. The owner confirmed there is no distributed version or signing lineage to preserve. Code 1 and name 1.0 remain available for the first release.

**Suggested sequence** — Record the baseline and decisions in M4.1–M4.3. Apply the build and manifest changes together in M4.4 so the first migrated build can launch with fake data. Test the API and state independently in M4.5–M4.6, then connect them in M4.7. Add tests alongside each change and run the complete suite in M4.8. The temporary screen is for development only. Map rendering and location belong to M5.

Paths in these steps are relative to `BaumkatasterWien/` unless stated otherwise.

- [x] **M4.1 · Inventory the legacy app.** Review `MainActivity.java`, `NetworkTask.java`, `Tree.java`, the manifest, layouts, resources and `BaumkatasterWien/TODO`. Capture current map modes, Vienna start position, zoom threshold, location button, marker height colours and tree information. Record what works and any build blockers. Preserve the baseline in Git for comparison.

  1. Use `de48ba8` as the comparison point. Follow the flow from `activity_main.xml` and the drawer through `MainActivity.onCameraChange`, `NetworkTask`, `AsyncResponse` and `MainActivity.onSuccess`. Compare the following source observations with a running legacy build if available.

     | Interaction | Behaviour in the legacy source |
     | --- | --- |
     | Launch and change style | Vienna at latitude 48.20833, longitude 16.373064, zoom 10. The drawer offers road, satellite, terrain and hybrid. |
     | Move the camera | Clears markers and requests the visible area at zoom 16 or higher. The PHP query sends latitude first. |
     | Tap My Location | Sets zoom 17 and allows the map to recenter. The code requests coarse and fine location, but the manifest declares only fine location. |
     | Inspect markers | Height codes 0–1 and the fallback use light green (up to 5 m), 2–3 bright green (up to 15 m), 4–8 dark green (above 15 m). These are class codes, not metre values. |
     | Tap a tree | Recenters, skips the next camera refresh and opens a window with species, planting year, height and crown diameter. |

  2. Record two defects as regression tests for M4.5–M4.6. The XML parser skips incomplete trees and the network task returns an empty list on failure. Keep the four items in `TODO` visible for M5–M6.
  3. Record the JDK, SDK, build command and result. If the legacy build cannot launch, capture the first blocker and label the table as source observations. A working Google Maps key is unnecessary for the Compose screen.

  **Done when** the comparison notes distinguish observed device behaviour from code inspection and identify which behaviours to revisit in M5–M6.

- [x] **M4.2 · Replace the build toolchain.** The baseline uses Gradle 5.6.4, Android Gradle Plugin 3.6.3, compile/target SDK 28 and minimum SDK 15. Choose a mutually compatible stable Android Studio, Gradle, AGP, JDK, Kotlin, Compose and SDK combination at implementation time. Check MapLibre requirements before choosing the minimum SDK. Record the device support tradeoff and pin the selected versions.

  1. Inspect `gradle/wrapper/gradle-wrapper.properties`, both Gradle build files, `settings.gradle` and `gradle.properties`. Flag JCenter, the obsolete `MaxPermSize` JVM option, Jetifier and the explicit multidex dependency for review.
  2. Start with the intended MapLibre Native Android artifact and Compose dependencies. Check their minimum SDKs and any compile SDK requirements. Compare the lowest compatible device API with a higher minimum, listing devices excluded and any compatibility work saved. Explain the recommendation before changing device support.
  3. Select AGP and its supported Gradle and JDK versions, then verify Android Studio, Kotlin integration, Compose compiler and library compatibility. Record the exact versions, SDK packages and Java/Kotlin bytecode targets. Check date/time support on the minimum API and plan desugaring if necessary.

  **Done when** another developer can install the chosen Android toolchain from the recorded versions and understand why the minimum SDK changed. Keep the backend wrapper and JDK configuration independent.

- [x] **M4.3 · Preserve upgrade compatibility.** Keep application ID `at.rueckgr.android.baumkatasterwien`. Set the namespace, review manifest permissions and exported components, confirm the existing signing arrangement and find the highest distributed version code. Keep signing material outside Git. Decide the display name separately in M6.

  1. Record the current Gradle values (`versionCode 1`, `versionName "1.0"`). Check the distribution history separately. Document the highest shipped code and reserve a higher one for the next release. If history is unavailable, record it as unresolved for M7.7.
  2. Identify who controls signing, whether a store manages the app signing key and how an upgrade can be tested. Compare public signing certificate fingerprints with a distributed build where possible. Distinguish the upload key from the app signing key. Never copy a keystore or password into the repository.
  3. Set the namespace to the existing Java package and keep the release application ID explicit. Export the launcher activity and review any other merged components. Retain `INTERNET`. The temporary screen must work without location access.

  **Done when** the expected release identity is documented and any missing distribution or signing evidence has a follow-up. Debug development can continue while those questions are open.

- [x] **M4.4 · Modernize the project structure.** Update the wrapper, repositories and dependency management. Remove JCenter and obsolete multidex setup where applicable. Introduce Kotlin, AndroidX, a Compose activity, Material 3 theme and string resources. Keep the app runnable during migration. A temporary municipality screen is sufficient for M4.

  1. Update the Android wrapper scripts, JAR and distribution together. Centralize plugin and dependency repositories in settings, use Google and Maven Central for libraries, and pin dependencies in a version catalog or equivalent. Remove `MaxPermSize`. Disable Jetifier once the dependency graph allows it. Remove the multidex library and `MultiDexApplication` together if the chosen minimum supports native multidex.
  2. Keep the existing `:app` module. Enable Kotlin and Compose, apply the M4.3 manifest changes and add a single Compose launcher. Use a distinct activity name if the Java activity still compiles alongside it. Keep the old activity out of the launcher intent filter.
  3. Render a fake municipality list with a Material 3 theme and string resources. Keep the screen independent of the old map fragment, drawer, API keys and backend. Isolate any legacy sources that block compilation, preserving the Git baseline for comparison.

  **Done when** `./gradlew --version` reports the intended JVM and Gradle, `./gradlew :app:assembleDebug` succeeds and the screen launches offline without a permission prompt. Inspect the merged manifest for the intended launcher and application ID.

- [x] **M4.5 · Build the API client.** Configure separate debug and release base URLs. Choose an HTTP client and JSON serializer. Implement typed requests and responses for all four routes below. Preserve nullable fields, decimal measurements, date semantics and 64-bit IDs. Handle timeouts, cancellation, gzip, HTTP cache revalidation and problem details.

  1. Configure the debug URL using the ADB tunnel above. Scope any cleartext exception to the debug source set and local host. Require an HTTPS release URL supplied through release configuration. Until M7 confirms a host, fail release assembly clearly if it is missing. Keep debug tests independent of release settings.
  2. A suggested starting point is Retrofit with suspend functions, a shared OkHttp client and Kotlin serialization. Provide adapters for decimal and date types. Match [RegistryModels.kt](../backend/src/main/kotlin/at/rueckgr/baumkataster/api/RegistryModels.kt) and the [API examples](api.md). Decode list envelopes separately from individual objects. Preserve nulls, tolerate extra fields and reject malformed required fields.
  3. Use named west, south, east and north bounds and locale-independent decimal points. Validate coordinate ranges and strict ordering for requests. Model a municipality extent separately because it may be a single point. A marker query covers all enabled cities in the box.
  4. Set finite connection and request timeouts, propagate cancellation to the HTTP call and enable transparent gzip and a bounded HTTP cache. Test the weak ETag sequence below. Classify HTTP failures by status even if the problem body is missing. Keep transport and decoding failures distinct from empty responses.

  **Done when** all four requests work against a local test server, including a marker ID larger than `Int.MAX_VALUE`, a tree number of `"007"`, a decimal circumference and a partially populated tree.

- [x] **M4.6 · Separate data and UI state.** Put network calls behind a repository. Use coroutines, ViewModels and StateFlow with lifecycle-aware collection. Model loading, content, empty and recoverable error states. Make the repository replaceable with a fake for tests.

  1. Define a repository interface with four suspend operations for listing municipalities, getting one municipality, finding markers by bounds and getting one tree by ID. Inject it into a ViewModel through its constructor. Supply a fake that can delay, succeed, fail or return an empty list.
  2. Expose read-only state for the list and the selected item separately. Loading details or failing a lookup should leave the municipality list usable. Treat a null last import as pending initial data. Preserve `sourceDate` as a calendar date and import and update times as instants.
  3. Start the initial load once per ViewModel. Collect with `collectAsStateWithLifecycle()`. Route selection and retry events back to the ViewModel. Cancel superseded work, ignore late results and propagate cancellation without showing an error.

  **Done when** fake responses demonstrate loading → content, loading → empty and failure → retry → content. Selecting B while A is delayed must never display A under B. Rotation must not start a duplicate initial request.

- [x] **M4.7 · Replace the XML network path.** Connect the temporary UI to the municipality list, show freshness and retry, and exercise a marker lookup followed by a detail lookup. Remove retired Java callbacks and XML parsing once their replacements work. Keep the PHP backend intact.

  1. Swap the fake for the live repository. List the names returned by the service with last import time or a pending label. On selection fetch `/municipalities/{id}` and display source date and attribution. Respect null fields and keep retry available for a failed request.
  2. Add a debug action to query the Vienna box from the backend setup instructions after the Wien import finishes. Show the marker count, select a returned ID and fetch `/trees/{id}`. Compare the ID, municipality and coordinates with the marker. Never hard-code a database ID or request markers for a whole city to find one tree.
  3. Exercise an empty box and a failed request separately. For 400 check request construction, for 404 clear the missing selection and offer refresh, and for 422 suggest a smaller box. Retry transient failures without resetting the entire screen.
  4. Once the live path passes, remove the Android calls to `baeume.php`, `NetworkTask.java`, `AsyncResponse.java` and unused XML model code. Remove references in the old activity in the same change. Track remaining Google Maps cleanup in M5.7. Leave `web/` and its import job untouched.

  **Done when** a developer can inspect a real tree through the temporary screen and recover from a disconnected backend without restarting the app.

- [x] **M4.8 · Test and automate.** Cover JSON fixtures, missing data, HTTP errors, cache revalidation, request cancellation and ViewModel state. Add a dedicated Android GitHub Actions workflow for debug assembly, lint and unit tests. Keep backend workflows independent. Document the required SDK and JDK.

  1. Replace the sample arithmetic test with project tests under `app/src/test/`. Review the obsolete `ApplicationTest.java` separately. Use synthetic fixtures and a local HTTP test server so CI needs neither Docker nor a populated database.
  2. Cover the following cases in addition to the state transitions in M4.6.

     | Test | Expected result |
     | --- | --- |
     | Vienna bounds under a German locale | Exactly one decoded `bbox=16.369,48.207,16.377,48.211` query parameter |
     | Missing measurements, open range, null extent and single-point extent | Retain the record and distinguish each case from zero |
     | Gzip, malformed JSON, timeout and cancelled request | Decode valid data, report real failures and suppress cancellation errors |
     | 200 with weak ETag → 304 → 200 with changed data | Send the original tag verbatim, reuse the first body, then expose the replacement body and tag |
     | 400, 404, 422 and 5xx | Distinct handling even if the server changes its error text |

  3. Add `.github/workflows/android.yml` at the repository root. Trigger it for Android and Android workflow changes on pushes and pull requests. Install the pinned JDK and SDK packages, set the run directory to `BaumkatasterWien` and execute the verification command below. Keep signing secrets and live services out of this job.

  **Done when** the clean checkout and CI checks pass. Record the commit, test device/API level, manual results and CI run link. Record any release checks still pending separately.

**Local verification** — [Results and remaining checks](../BaumkatasterWien/README.md#m4-verification--2026-12-25). The checkboxes track implementation. Hosted CI, an installed-device smoke test and a live Vienna tree lookup are still pending.

**Verify M4** — From a clean checkout, run the following from the Android project and confirm that CI runs equivalent checks.

```sh
cd BaumkatasterWien
./gradlew :app:assembleDebug :app:lintDebug :app:testDebugUnitTest
```

Launch the debug build. Confirm that the four enabled municipalities load from the local service, that disconnection produces a useful error and that retry recovers. Verify that the release configuration contains no local URL or development credentials.

### API contract to carry into M5 and M6

All paths below are relative to `/api/v1`. The current IDs are `WIEN`, `GRAZ`, `LINZ` and `INNSBRUCK`. Populate the selector from the server.

| Request | Android use |
| --- | --- |
| `GET /municipalities` | Read the `municipalities` array for navigation and availability |
| `GET /municipalities/{id}` | Read extent, attribution, licence, source date and last successful import |
| `GET /trees?bbox=west,south,east,north` | Read the `trees` array for markers, IDs, coordinates and height bounds |
| `GET /trees/{id}` | Load normalized details for a selected marker |

- API v1 uses **longitude first**. The PHP client sends latitude first. Test the conversion with a known Vienna location. The map SDK may use a different argument order.
- Keep the server tree ID as a Kotlin `Long`. Keep the municipal tree number as text, including leading zeros. A tree ID belongs to one database installation.
- An empty result can mean a valid empty viewport or an unfinished first import. Check municipality freshness. HTTP 400 indicates an invalid request, 404 a missing or disabled resource and 422 an oversized viewport. The default limit is 5,000 markers and can change. Never assume a partial list was returned.
- Reuse a cached body on HTTP 304. Preserve the full weak ETag when sending `If-None-Match`. Prefer the HTTP client's cache support and test that an updated import is visible.

## M5 · OpenStreetMap and MapLibre

**Goal** — Render and interact with trees in all four municipalities using an OpenStreetMap-based map.

See [M5 provider decisions, usage and verification](android-map.md) for the five available backgrounds, map controls, automated tests and remaining release checks.

- [x] **M5.1 · Select the map service.** Evaluate hosted and self-hosted OSM-based tiles for Austrian coverage, styles, availability, cost, request limits, offline rights, privacy and attribution. Decide which road, terrain, satellite and hybrid modes can be offered. Confirm imagery rights separately. Record the decision and budget before production use.
- [x] **M5.2 · Integrate MapLibre Native.** Verify compatibility with the chosen Android toolchain. Connect the map to Compose and its lifecycle. Configure style URLs, fonts, sprites, tokens and visible attribution. Handle style loading, network errors, rotation and recreation.
- [x] **M5.3 · Implement camera and location controls.** Provide pan, zoom and recenter actions. Use the municipality extent when available, with padding for a single point and a fallback for missing bounds. Request foreground location only when needed. Support approximate access, denial, disabled location services and browsing without permission.
- [x] **M5.4 · Connect viewport requests.** Load on camera idle, debounce rapid movement, skip duplicate views, cancel obsolete requests and discard late responses. Test bounding-box order, valid coordinate ranges and viewport edges. Start testing near the legacy zoom threshold of 16 and tune it on devices.
- [x] **M5.5 · Render efficiently.** Use map sources and layers for markers, height classes, unknown heights, selection and clustering. Keep the old 5 m and 15 m thresholds as a reference. Decide how to display ranges crossing a threshold. Test a dense viewport. Client clustering requires a successful marker response. Show a zoom-in prompt on 422.
- [x] **M5.6 · Connect marker selection.** Fetch details by server ID on tap, distinguish a cluster from a tree, preserve selection across redraws and handle a tree disappearing after an import. Verify that selecting a marker does not trigger a camera or network loop.
- [x] **M5.7 · Retire Google Maps integration.** Remove the Maps SDK dependency, obsolete map code, manifest metadata and debug/release key resources. Review any previously distributed keys and restrictions before revoking anything older installations still need. Test without a Google Maps key.

**Verify M5** — Exercise all four cities, rapid pans, dense and empty areas, permission denial, loss of connectivity, rotation, style switching and recovery. Confirm correct marker placement against known coordinates, readable attribution and stable memory use. Record which legacy map modes remain available.

## M6 · Application functionality and user interface

**Goal** — Complete the user journeys and make the application usable across screen sizes, themes and accessibility settings.

See the [M6 interface and verification notes](android-ui.md) for navigation, storage, accessibility, device checks and remaining release checks.

- [x] **M6.1 · Finish navigation.** Build a Material 3 municipality picker and map controls. Use the selected city's extent to frame the map. Decide whether to retain “Baumkataster Wien” as the display name now that four cities are supported.
- [x] **M6.2 · Restore preferences.** Remember the last map viewport, municipality and supported style. Define first-launch, reset and fallback behaviour. Avoid storing a history of device locations. Cover recreation and process death.
- [x] **M6.3 · Build the tree detail sheet.** Display common and scientific names, municipality, tree number, planting year or supplied text, height, crown diameter and trunk circumference. Format metres and centimetres correctly. Handle exact, ranged, open-ended, estimated and unknown values. Preserve decimal precision and never render missing values as zero.
- [x] **M6.4 · Finish loading and error states.** Distinguish initial import, no trees, zoom required, unavailable city, removed tree, network failure and map-style failure. Provide recovery without losing the user's place. Ensure old data cannot appear as the newly selected city's results.
- [x] **M6.5 · Add About and source information.** Display municipal credits, licence information, source date and last successful import with distinct labels. Include map and imagery credits, third-party notices and privacy information. Keep required map attribution visible on the map.
- [x] **M6.6 · Polish and test accessibility.** Review light and dark themes, contrast, scalable text, touch targets, TalkBack, keyboard focus, landscape and larger screens. Provide an accessible way to inspect nearby trees. Use localized strings and locale-aware dates and measurements.
- [x] **M6.7 · Test complete journeys.** Add Compose UI tests for choosing a city, selecting a tree, handling missing fields, retrying after errors and restoring preferences. Check the original TODO list for remembered map state, map type, About and smoother tree loading.

**Verify M6** — Starting with a fresh install and location denied, choose each municipality, zoom to a tree, open and dismiss its details, inspect data credits, restart and verify restored state. Repeat in dark mode and with large text. Record any deliberate differences from the legacy app.

### M6 follow-up · Open directly on the map

The [map-first flow](android-ui.md) supersedes the original picker-first
navigation and saved municipality in M6.1 and M6.2.

- [x] Start with Austria or the previous view. Offer a single automatic
  permission request and attempt one foreground fix per cold launch when
  granted. Keep the camera in place on denial or failure.
- [x] Keep the municipality picker and add overview labels for navigation.
  Home returns to Austria. Retain the camera and style across launches.
- [x] Show all trees in the viewport. Resolve detail provenance from the
  marker and its municipality. Keep the map usable during metadata failures.
- [x] Cover mixed sources, migration, location handling and navigation in
  tests. Record emulator results in the Android interface guide.

## M7 · Production release and migration

**Goal** — Deploy the Kotlin service and release the Android update with a tested recovery plan. Keep legacy users served throughout the transition.

### M7A · Backend readiness

- [ ] **M7.1 · Resolve release decisions.** Confirm the production API hostname, hosting, reverse proxy, map provider, distribution channel and release owner. Recheck the Graz layer licence and units, Innsbruck licence version and all required attribution against the source notes. Resolve outstanding publication questions before rollout.
- [ ] **M7.2 · Prepare the production stack.** Verify the current GHCR publishing rules in `.github/workflows/backend.yml`. Confirm that the intended image exists and pin a tested commit tag or digest. Configure persistent PostGIS storage, separate credentials, TLS, routing, network access and a policy for Swagger and Actuator exposure.
- [ ] **M7.3 · Exercise backup and recovery.** Schedule database backups, define retention and restore one into an isolated environment. Verify Flyway history, tree IDs, spatial queries and import metadata. Document image rollback and database recovery separately, including migration compatibility.
- [ ] **M7.4 · Verify imports.** Check the first real import for all enabled cities, compare coverage and representative records with the sources, inspect rejected rows and review safeguards. Enable `IMPORT_ENABLED=true` on one scheduler instance. Verify `0 9 10 4 * *` in `Europe/Vienna`, the fourth day of each month at 10:09. Document how to recover a missed or failed run.
- [ ] **M7.5 · Monitor and test.** Check health, HTTP error rates, latency, disk usage, backups and import freshness. Alert on failed or stale imports even when health is green. Review log retention and avoid unnecessary location data. Run the isolated benchmark and approved staging tests. Verify compression, revalidation, limits and failure handling through the reverse proxy.

### M7B · Android release readiness

- [ ] **M7.6 · Validate the supported device matrix.** Cover the minimum and target Android versions, phones and tablets, emulators and physical devices. Test dense marker performance, memory, poor connectivity, approximate and denied location, accessibility and lifecycle changes. Run unit, lint and connected UI tests.
- [ ] **M7.7 · Verify first-release signing.** Confirm the application ID, signing ownership, upload credentials and version code. Test a clean install. Rehearse a signed upgrade with two internal builds before rollout. Verify the release build with optimization enabled, production HTTPS, map styles and native libraries.
- [ ] **M7.8 · Prepare distribution.** Build and verify the signed release bundle or APK. Review current store requirements, permission explanations, privacy policy, data disclosures and third-party notices. Prepare screenshots, release notes, support information and an internal test release.

### M7C · Rollout and legacy retirement

- [ ] **M7.9 · Run both systems in parallel.** Verify the old Android app against the PHP XML endpoint and the new app against the Kotlin JSON endpoint. Keep both data stores and their respective import jobs working. Check for accidental routing conflicts.
- [ ] **M7.10 · Stage the rollout.** Define success criteria, pause conditions, recovery steps and an observation period before rollout. Monitor crashes, API and tile errors, latency, data freshness and legacy usage. Verify a response plan for a broken app release and for a backend regression.
- [ ] **M7.11 · Retire legacy services separately.** Agree on a support cutoff based on observed usage and communicate it. With explicit retirement approval, archive the PHP configuration and database, verify backup recovery, then disable the old cron job and endpoint in a controlled sequence. Retire obsolete credentials and infrastructure only after the recovery window.
- [ ] **M7.12 · Close the release.** Record the released app version, image digest, migration versions, deployment and rollback runbooks, backup restore evidence, monitoring ownership and remaining support obligations.

**Verify M7** — Confirm a working signed upgrade, production data for all supported cities, successful monitoring and restore checks, and a recorded legacy retirement decision. Track any remaining legacy support as an open task until it is complete.

## Optional backlog

Keep these items separate from the first release estimate. Check API changes, privacy, licensing and storage costs before scheduling them.

- [ ] Filter trees by species, age or height.
- [ ] Search by species or other tree attributes.
- [ ] Save favourite trees and handle IDs that no longer resolve.
- [ ] Add offline tree data and offline map areas where the provider permits them.
- [ ] Add further interface languages.

## Suggested prompt for the next session

> Continue Baumkataster modernization on the `modernization` branch. Read this M4–M7 checklist and the repository documentation. M1 through M3c are complete at `de48ba8`. Check the M4 implementation and verification notes in BaumkatasterWien/README.md. Read docs/android-map.md for M5 decisions and verification. Read docs/android-ui.md for M6 behaviour and verification. Continue with M7A. Preserve the application ID, the Kotlin API contract and the PHP service. Keep the release work separate from the Android milestones.
