# Publication checklist

Paul Staroch publishes **Baumkataster** for Android 6.0 and later. The first
channel is [GitHub Releases](https://github.com/paulchen/baumkataster/releases).
Follow the [signing guide](android-release.md) and [rollout record](rollout.md).
Tagging a version publishes the APK automatically. Keep the candidate untagged
during review.

## Public information

- [German listing](../BaumkatasterWien/metadata/de-AT/) and
  [English listing](../BaumkatasterWien/metadata/en-US/) contain the title,
  short and full descriptions. Review [the release introduction](../BaumkatasterWien/metadata/release.md)
  before every tag. GitHub prepends it to the generated changelog.
- Publish [the bilingual policy](../PRIVACY.md) by merging it into the public
  default branch. Before release, open the
  [exact app link](https://github.com/paulchen/baumkataster/blob/master/PRIVACY.md)
  and [GitHub Issues](https://github.com/paulchen/baumkataster/issues)
  signed out. Check the same links in About with the registry offline.
  Use android@rueckgr.at for private questions.
- Review the proposed bases for processing, recipients, retention and
  transfers against [GDPR Articles 5, 6 and 13](https://eur-lex.europa.eu/eli/reg/2016/679/oj/eng).
  Confirm that keeping full IP addresses and map bounds for one year is
  necessary for the stated purposes. If changing the server configuration,
  update the policy and the in-app explanations together.
- In public bug reports give the app version, device model, Android version,
  selected map style and steps using a public landmark. Remove private map
  positions, notifications and identifying details. Report incorrect municipal
  records to the relevant [source](imports.md#municipal-sources).

## Screenshots

After a push affecting Android on `modernization`, or a manual branch run,
download **android-screenshots-36** from Actions within seven days. The
disposable English tablet emulator uses the updated optimized test APK
and the production service. After verifying the upgrade it captures the
picker, the map in Graz, the distance list and a tree detail sheet. Missing
screenshots produce a warning. A successful upgrade alone does not establish
that the imagery rendered. Tags and pull requests skip capture. No images
are published automatically.

Review every PNG at full resolution. Discard frames with loading indicators,
blank tiles, private details, clipped labels or missing map attribution.
Keep the original linked credits visible in the app and preserve them in
screenshots. Credit the underlying data and map in the accompanying copy.
For German and English phone captures use a clean test phone or emulator,
select the device language, decline location, choose Graz and zoom to tree
level. Repeat the same four views. Capture each one with
`adb exec-out screencap -p > 02-map.png` using a distinct filename per view.
Record device, language, version and review date with the approved assets.

## Data and map review · 2026-12-26

The app standardizes names, coordinates and measurements and adds symbols
and clusters. Use the linked [CC BY 4.0 terms](https://creativecommons.org/licenses/by/4.0/)
for data confirmed under that licence. The API supplies municipal credits
and, when available, source dates separately from import times.

| Data | Evidence and remaining action |
| --- | --- |
| Wien | [City terms](https://digitales.wien.gv.at/ogd-nutzungsbedingungen/) require Datenquelle: Stadt Wien – [data.wien.gv.at](https://data.wien.gv.at/). CC BY 4.0. |
| Linz | [Catalogue](https://www.data.gv.at/datasets/f660cf3f-afa9-4816-aafb-0098a36ca57d) identifies Stadt Linz – [data.linz.gv.at](https://data.linz.gv.at/) and CC BY 4.0. The current CSV sample dated 2026-07-01 matched production. |
| Graz | [Catalogue distributions](https://www.data.gv.at/api/hub/search/datasets/cb3fb7aa-4b79-41b1-aeb9-cd60d575fe92) specify CC BY 4.0. The linked [layer 2](https://geodaten.graz.at/mapping/rest/services/OGD_WFS/MapServer/2?f=json) still identifies Bohrpunkte. [Layer 15](https://geodaten.graz.at/arcgis/rest/services/OGD/OGD_WFS/MapServer/15) identifies Baumkataster and estimated measurements but omits their units and licence. The API reports the catalogue licence. Paul Staroch specifies CC BY 4.0 for this layer. Units are plausible from stored data and have not been independently confirmed by the city. |
| Innsbruck | [Download metadata](https://www.data.gv.at/api/hub/search/datasets/df4cc7ae-ead7-49aa-bcb8-b018f169162d) reports CC_BY without a version. Paul Staroch specifies CC BY 4.0. V5 applies this version to the API metadata. The available distribution dated 2026-01-14 matched production. |

The owner specified both licence versions on 2026-12-26. These decisions
are distinct from direct confirmation by the data publishers. If further
evidence is needed, contact stadtvermessung@stadt.graz.at about layer 15
and the estimated units (m, m, cm) and post.vermessung-gis@innsbruck.gv.at
about the unversioned download. Record any correction in a new migration.

### Map demand and notices

See [styles and tile sources](android-map.md#provider-decision). For planning,
a viewport spanning 1,080 × 1,920 raster pixels can intersect up to 6 × 9
tiles of 256 pixels per layer at native scale. Five simultaneous cold views
over ten seconds would average 27 requests/s for one layer or 54 for two.
This illustrative burst excludes panning, overscan and retries. Device pixel
ratio, zoom and caching change actual counts. Neither service reserves this
capacity. Keep the initial tile budget at €0 and reassess before promotion.

- [OSM tile policy](https://operations.osmfoundation.org/policies/tiles/)
  requires visible linked credit, identifiable requests, cache reuse and
  conditional revalidation. Verify the app User-Agent and repeat-view cache
  hits on a test device. Respect HTTP freshness and validators. Keep zoom
  prefetch disabled and do not bulk-download tiles or load-test public services.
- [basemap.at terms](https://basemap.at/) cover online maps under CC BY 4.0.
  Keep the linked “Grundkarte: basemap.at” credit for streets,
  [aerial imagery](https://basemap.at/orthofoto/), [terrain](https://basemap.at/gelaende/)
  and [overlay](https://basemap.at/overlay/). Hybrid and terrain each use two
  layers. Confirm attribution with the detail sheet open and after rotation.
  Pause promotion on rate limits or missing imagery.

### Software in the APK

Review `./gradlew :app:dependencies --configuration releaseRuntimeClasspath`
from BaumkatasterWien after upgrades. Compare against
[the bundled texts](../BaumkatasterWien/app/src/main/res/raw/) in About.
AndroidX, Compose, Material, Kotlin, kotlinx, Retrofit, OkHttp, Okio, Gson,
Timber, annotations, ListenableFuture and MapLibre GeoJSON/Turf use Apache 2.0.
Keep the [MapLibre Android 12.3.0 notices including native dependencies](https://github.com/maplibre/maplibre-native/blob/android-v12.3.0/platform/android/LICENSE.md)
and [Gestures 0.0.4 notices](https://github.com/maplibre/maplibre-gestures-android/blob/0.0.4/LICENSE.md).
OkHttp packages the [Public Suffix List](https://publicsuffix.org/list/) under
MPL 2.0. The [desugared JDK libraries](https://github.com/google/desugar_jdk_libs)
2.1.5 use [GPLv2 with the Classpath Exception](https://github.com/google/desugar_jdk_libs/blob/master/LICENSE).
Verify matching source availability and distribution obligations for these
components before public distribution. Retain the dependency report with the
candidate and inspect the optimized APK for all five notice files.

## Future Google Play submission

Keep Play disabled until a developer account and upload key are available.
Recheck [target SDK](https://developer.android.com/google/play/requirements/target-sdk),
[review requirements](https://support.google.com/googleplay/android-developer/answer/9859455)
and [visual specifications](https://support.google.com/googleplay/android-developer/answer/9866151)
at submission. Prepare the 512 × 512 icon, 1024 × 500 feature graphic and
approved phone and tablet screenshots. Complete content rating, intended
audience, ads (none), app access (no login) and contact information.
For a [new personal account](https://support.google.com/googleplay/android-developer/answer/14151465)
plan for at least 12 continuously opted-in closed testers for 14 days
before applying for production access. GitHub testing is separate.

Review the [User Data policy](https://support.google.com/googleplay/android-developer/answer/10144311)
and [Data safety form](https://support.google.com/googleplay/android-developer/answer/10787469)
against the final binary, providers and actual server logs.

| Flow | Assessment for the form |
| --- | --- |
| Location | Optional foreground approximate or precise fix for centring. No background permission. Viewport bounds and tiles can reveal precise location after centring. Assess location collection and sharing by recipient, even if coordinates are derived. |
| Registry | IP, time, requested area and selected IDs support map and detail lookups. Apache combined logs retain requests locally for one year. Review identifiers and app interactions. This processing is not ephemeral. |
| Tiles | Direct requests to OSM or basemap.at include IP, tile coordinates and app User-Agent. Evaluate third-party sharing separately. Do not assume service-provider exemptions or ephemeral processing. |
| Local state | Last camera/style, prompt flag, cache and Android saved state. No account, advertising or analytics SDK. Clearing the view is separate from clearing app storage. |
| Support | Voluntary public GitHub reports and private email. Avoid requesting sensitive diagnostics. |

Confirm that the policy URL satisfies Play's accessibility requirements at
submission. Record the reviewed answers and changes before uploading an AAB.
