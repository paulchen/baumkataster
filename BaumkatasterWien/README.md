# Baumkataster · Android

Open this directory as its own Gradle project. The [interactive map](../docs/android-map.md)
opens on Austria or the last saved view. Switch between
OpenStreetMap and four basemap.at backgrounds with the layers button.
See [privacy and support](../PRIVACY.md) and [publication checks](../docs/publication.md).

## Build and test

Use Android Studio with AGP 9.5 support (this workspace uses 2026.2.3).
Set the Gradle JVM and shell `JAVA_HOME` to **JDK 25**. The app targets
Java 17 for both Java and Kotlin compilation. Set `ANDROID_HOME` to
the SDK directory or let Studio write `local.properties`. Install Android
SDK Platform 36, Build Tools 36.0.0 and Platform Tools.

```sh
./gradlew --version
./gradlew :app:assembleDebug :app:lintDebug :app:testDebugUnitTest
```

[Android CI](../.github/workflows/android.yml) runs these build and test tasks
independently of the backend. The default tests use MockWebServer and a fake
repository. No device, map key, signing secret or live import is required.
Find the APK under `app/build/outputs/apk/debug/` and reports under
`app/build/reports/`.

## Choose the debug service

Normal debug builds use `https://android.rueckgr.at/baumkataster/api/v1/`.
An adb tunnel alone does not redirect HTTPS requests. To use the local
backend, build with `-PregistryLocal=true` as below. Reinstall without
the flag to return to the hosted service.

## Run against the local service

Start the [local backend](../README.md#start-locally) on port 8080. With
one emulator or a USB device connected, run from this directory

```sh
adb reverse tcp:8080 tcp:8080
./gradlew -PregistryLocal=true :app:installDebug
adb shell am start -n at.rueckgr.android.baumkataster.debug/at.rueckgr.android.baumkatasterwien.MainActivity
```

1. On first launch, grant location to centre on a fix or decline to keep
   Austria in view. Tap a municipality label or open the picker at the top
   left. Selecting a city moves the camera. All sources in view are included.
2. Tap **+** in the footer to zoom to tree level. Tap a tree or choose
   **Show list** (**Liste öffnen**) and select a row. Check the names,
   numbers and measurements, then dismiss the sheet. No location access
   is needed. The information button shows data sources and licences.
3. Switch backgrounds, pan and force-stop the app. Reopen it within six hours
   and check that the view stays in place. Tap the location button or return
   after at least six hours away to centre on your location if available.
   To reset, open the picker and choose **Clear saved view**.
   See [navigation, preferences and accessibility](../docs/android-ui.md).
4. To check recovery, remove the tunnel with
   `adb reverse --remove tcp:8080` and refresh the picker. If an existing
   connection is still open, force-stop and reopen the app. Expect an error.
   Restore the tunnel and tap **Retry**. Remove the tunnel when done.

To exercise all four routes on the host without an emulator, run

```sh
TEST_LOCAL_REGISTRY=true ./gradlew :app:testDebugUnitTest
```

For this invocation, `TEST_LOCAL_REGISTRY=true` selects
`http://127.0.0.1:8080/api/v1/` for debug and enables two optional tests
against the host service. Neither test needs adb. The HTTP test
expects the four default municipalities, at least one completed import
and a populated example viewport for each imported city. The Robolectric
Compose test checks the four cities and restores saved UI state with
the source information open. Both tests are excluded from normal Gradle runs.

## Migration decisions

- At `de48ba8` the legacy app assembled with JDK 8, Gradle 5.6.4 and SDK 28
  after installation of the old SDK packages. The [behaviour inventory](../docs/modernization-m4-m7.md#m4--android-project-modernization)
  comes from source inspection. The old XML code dropped incomplete trees and
  converted failures to empty lists. Both cases have regression coverage.
- Gradle 9.9.4, [AGP 9.5.3 with built-in Kotlin](https://developer.android.com/build/releases/agp-9-5-0-release-notes),
  Kotlin and Compose compiler 2.2.10, Compose BOM 2025.10.01, JVM target 17,
  compile and target SDK 36. Both builds use JDK 25 with separate Gradle wrappers.
- Minimum API 23 matches the manifest in the
  [MapLibre Native 12.3.0 AAR](https://repo.maven.apache.org/maven2/org/maplibre/gl/android-sdk/12.3.0/).
  This excludes API 15–22. Core library desugaring keeps date handling
  available on API 23–25. See the [map decisions](../docs/android-map.md).
- The Compose launcher replaces the old map activity. Its Google Maps
  dependency, metadata and key resources were removed together. No key was
  revoked. M5 uses native map layers for tree markers.
  M5 adds optional foreground location for recentering. Local debug builds use the
  loopback tunnel. API 23 lacks per-domain cleartext policy, so the manifest
  exception there is debug-wide. API 24+ limits it to 127.0.0.1. HTTP
  redirects are disabled.
- M7B changes the application ID to `at.rueckgr.android.baumkataster`
  for the first public release. The Kotlin namespace stays
  `at.rueckgr.android.baumkatasterwien`. Debug adds `.debug` to the new ID.
  Builds with the earlier ID remain separate installations with their own data.

## Release configuration

Pushing a release tag such as `android-v1.0.0` triggers GitHub Actions
to test, sign and publish a GitHub Release with the APK and generated notes.
Follow the [GitHub release guide](../docs/android-release.md) to set up
the permanent signing key before pushing the first tag. Untagged builds
default to version 1.0.0 (1000000). Release builds require an explicit
HTTPS base URL with path `/api/v1/` or `/baumkataster/api/v1/`.

```sh
./gradlew :app:assembleRelease :app:bundleRelease \
  -PregistryReleaseTag=android-v1.0.0 \
  -PregistryReleaseUrl=https://android.rueckgr.at/baumkataster/api/v1/
```

These outputs are optimized and unsigned. Keep keys outside Git.

## M4 verification · 2026-12-25

Local working tree based on `de48ba8`. No hosted workflow run yet.

| Check | Result |
| --- | --- |
| Clean source copy without project caches, generated files or local properties | Debug APK, lint and all 12 default tests passed. Lint reported 0 errors and 20 warnings about versions, target SDK and legacy marker resources. |
| Local stack with both optional tests enabled | All 14 passed. The API returned all four cities. The three populated example boxes returned 121 markers in Graz, 219 in Innsbruck and 143 in Linz. The app fetched details from their IDs. |
| Compose on Robolectric API 35 | The live activity listed all four cities and retained the Graz tree after recreation. A fake repository exercised the error screen, retry and recovery. |
| Release packaging | A missing URL failed the build as intended. The unsigned example APK retained the release ID, disabled cleartext and contained the supplied HTTPS endpoint without the debug base URL. |

Vienna's upstream WFS returned HTTP 500 with page sizes 30000 and 5000.
The local service listed Wien with a pending first import. Repeat the Wien
tree lookup after a successful import. The API 36 software emulator lacked
KVM and did not finish booting during validation. An installed-device run,
including tunnel removal and recovery, and a hosted CI run remain unverified.
