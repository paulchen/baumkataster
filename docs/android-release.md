# Publish Baumkataster on GitHub

After the one-time setup, pushing a version tag publishes a signed APK with
automatically generated notes on [GitHub Releases](https://github.com/paulchen/baumkataster/releases).
The [Android workflow](../.github/workflows/android.yml) works without a
Google Play account. Branch pushes, pull requests and manual runs cannot
publish a release.

## One-time setup

### 1. Create and back up your app signing key

Use the **same permanent key for every public APK**. If you already have
a private keystore you intend to use for this app, skip generation and use
its actual path, alias and passwords below. Otherwise run this once on
your own computer with JDK 25 on PATH.

```sh
mkdir -p "$HOME/.android/keystores"
(
  umask 077
  keytool -genkeypair -storetype PKCS12 \
    -keystore "$HOME/.android/keystores/baumkataster-release.p12" \
    -alias baumkataster -keyalg RSA -keysize 4096 -validity 10000
)
```

Choose a strong password when prompted. Keep a secure backup of the file
and password outside Git and GitHub. Losing the key can prevent updates
to existing installations. Record the SHA-256 certificate fingerprint
from this command so you can verify future downloads.

```sh
keytool -list -v -alias baumkataster \
  -keystore "$HOME/.android/keystores/baumkataster-release.p12"
```

### 2. Configure the GitHub repository

1. Open **Settings → Environments → New environment** and name it
   `android-release`. Under deployment branches and tags select the
   option for selected branches and tags. Add a **tag** rule for
   `android-v*`. Protect that tag pattern against unauthorized creation,
   changes and deletion in repository rulesets.
2. Add the four **environment secrets** below. For the first value run
   `base64 -w 0 "$HOME/.android/keystores/baumkataster-release.p12"`
   on Linux. Copy the entire result. Treat this text like the private key.
3. For automatic publication, leave required reviewers off. If you enable
   [environment approval](https://docs.github.com/en/actions/how-tos/deploy/configure-and-manage-deployments/manage-environments),
   signing waits for approval in Actions. Review the tagged workflow and
   scripts before approving access to the permanent key.
4. Confirm the repository is public if anyone should be able to download
   the APK. Private repository releases require repository access.

| Secret | Value for the key generated above |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | Base64 output from step 2 |
| `ANDROID_KEY_ALIAS` | `baumkataster` |
| `ANDROID_STORE_PASSWORD` | Keystore password |
| `ANDROID_KEY_PASSWORD` | Same password for this PKCS12 key |

The workflow uses GitHub's built-in token. Only the publication job gets
`contents: write`. The signing job receives the keystore separately and
removes its temporary copy on exit. Gradle and the emulators run without
the permanent key.

## Private test APK

Paul Staroch coordinates a seven-day private trial before tagging.
Build the optimized release and bundle with the [verification commands](#verify-the-build)
from the candidate checkout. Use the same release URL and version properties
as the intended tag. In `BaumkatasterWien/` run

```sh
ci/internal-apk.sh
```

Share only `build/internal/baumkataster-test-only.apk` and its printed
SHA-256 privately with invited testers. This is a local file, never a
GitHub Release asset. The script signs the existing release APK with a
fresh disposable key and discards the key on exit. Each run replaces the
test file. Record the checksum with the trial dates.

Use a spare test device or profile. This build uses the public application
ID but a different certificate. Testers must uninstall it before installing
a different trial build or the public APK, losing its local settings. Use
`ci/upgrade.sh` separately to test an in-place update with a shared test key.
Record results in the [rollout record](rollout.md).

## Publish a version

1. Commit and push the Android changes, including the workflow and
   `BaumkatasterWien/ci/`. Check **Actions → Android build** on
   `modernization` and complete the [device checks](#device-checks).
   Review [publication materials](publication.md), the [rollout record](rollout.md)
   and [bilingual release introduction](../BaumkatasterWien/metadata/release.md).
   Confirm the privacy link works without authentication on `master`.
2. Check out the exact commit you want to release. Review it with
   `git log -1`. **Pushing the tag below starts public distribution.**
   For the first release, run these commands from the repository root.

   ```sh
   git tag -a android-v1.0.0 -m "Baumkataster 1.0.0"
   git push origin android-v1.0.0
   ```

3. In **Actions → Android build**, follow the tag run. Build, lint, unit
   tests and both emulator jobs must pass before signing. Approve the
   environment if configured. The final job creates the GitHub Release
   **Baumkataster 1.0.0** with the introduction from the tagged commit followed
   by [generated notes](https://cli.github.com/manual/gh_release_create)
   and the installable file `baumkataster-1.0.0.apk`.
4. Check the [release page](https://github.com/paulchen/baumkataster/releases).
   Download the APK under **Assets**. To verify the signing certificate,
   compare the reported SHA-256 digest with your saved fingerprint.

   ```sh
   "$ANDROID_HOME/build-tools/36.0.0/apksigner" verify --print-certs baumkataster-1.0.0.apk
   ```

For the next release repeat these steps with a higher version, for example
`android-v1.0.1`. The APK keeps the same application ID
`at.rueckgr.android.baumkataster`. Builds under the old Wien ID remain
separate installations.

### Version rules and retries

Use `android-vMAJOR.MINOR.PATCH` with decimal components and no leading
zeroes. Minor and patch must each be below 1000. The version code is
`major * 1000000 + minor * 1000 + patch` and must be in 1–2100000000.
Tag `android-v1.0.0` produces 1.0.0 with code 1000000. Untagged builds
default to the same version. Reproduce a tag locally with
`-PregistryReleaseTag=android-v1.0.0`.

For a transient failure, fix the configuration and rerun the failed jobs
on the original tag. Check Releases for a draft after an interrupted
upload. GitHub CLI creates a draft before uploading the asset. Inspect
it before retrying. The workflow never overwrites an existing published
release. Use a new version for code changes. Keep the matching R8 mapping
from the `android-unsigned` Actions artifact before its 30-day expiry.
The signed APK is also retained as an Actions artifact for 14 days.
Only the APK is attached by the workflow to the release.

## Add Google Play later

1. When enrolling in [Play App Signing](https://developer.android.com/studio/publish/app-signing),
   choose to supply your **existing GitHub app signing key**. Follow Play
   Console's encrypted key export instructions. Having Google generate
   a different signing key would break the planned cross-channel updates.
2. Create and register a separate upload key for Play. Keep the GitHub APK
   signing secrets unchanged. The current workflow builds an unsigned AAB
   for validation. A future Play upload needs an AAB signed with the upload
   key and a separate publishing step.
3. Check that the Play app signing certificate matches the saved GitHub
   fingerprint. Test updates in both directions with increasing version
   codes before opening the Play release to everyone.

## Verify the build

Run in `BaumkatasterWien/` with the [Android build prerequisites](../BaumkatasterWien/README.md#build-and-test).
Set `ANDROID_HOME` and use JDK 25 on PATH. The verification scripts use
Bash, Python 3.9+, GNU readelf, OpenSSL and Android Build Tools 36.0.0.

```sh
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest \
  :app:lintDebug :app:lintRelease :app:assembleRelease :app:bundleRelease \
  -PregistryReleaseUrl=https://android.rueckgr.at/baumkataster/api/v1/
python3 ci/check-native.py app/build/outputs/apk/release/app-release-unsigned.apk \
  app/build/outputs/bundle/release/app-release.aab
```

Release builds use R8 with the optimized Android defaults, dependency
consumer rules and resource shrinking. Keep the matching
`app/build/outputs/mapping/release/mapping.txt` for crash retracing.
The native check compares the APK and AAB libraries, requires MapLibre for
arm64-v8a, armeabi-v7a, x86 and x86_64, and checks APK alignment and 64-bit ELF
segments following the [Android 16 KB guide](https://developer.android.com/guide/practices/page-sizes).
Also test the actual build on a 16 KB device. Check the page size using
`adb shell getconf PAGE_SIZE`.

## Device checks

The [Android workflow](../.github/workflows/android.yml) builds the
instrumentation APK and runs the JVM suite. On Android pushes to `modernization`,
pull requests, manual runs and release tags it starts an API 23 phone and
API 36 tablet emulator. Manual dispatch is available once the workflow
is on the default branch.
For a dedicated local test device run `./gradlew :app:connectedDebugAndroidTest`.
The native map test uses the real activity, simulates a previous location
denial, switches between all five styles, checks native sources and the tree
layer, recreates the activity and checks the About dialog and selected style.
The test assumes location is initially ungranted. It can contact map providers
and the configured debug API. It does not assert successful tile downloads.

For an upgrade rehearsal use a **clean disposable API 36 emulator**.
Set `ANDROID_SERIAL` to its serial as shown by `adb devices`, then run
`ci/upgrade.sh`. This builds two optimized releases against production,
signs both with one temporary key and verifies signatures and native code.
It checks a fresh install and an in-place update with increasing version
codes, retained approximate location permission, a persisted non-default
style, the public municipality list and a running process. This test assumes
an English tablet emulator and working production HTTPS.
The key is discarded on exit. Discard the emulator after the test.

## Manual acceptance record

Record commit, version, certificate fingerprint, API level, ABI, device,
page size, result and evidence for each case. Repeat on a physical phone
and tablet with the optimized candidate. Add Play internal testing when
that channel is available.

| Case | Expected result |
| --- | --- |
| First launch and location | Deny, retry, grant approximate on API 31+, then precise. Browsing works without a fix and manual panning takes precedence. |
| Dense map | Pan and zoom in central Wien. Check marker lists, tree details, clusters and zoom prompts. Compare `adb shell dumpsys meminfo PACKAGE` before and after repeated style switches. |
| Providers | Verify streets, orthophoto, hybrid, terrain and OSM imagery, overlay order, credits and tree markers over HTTPS. |
| Unreliable network | Disconnect while panning and opening details, then reconnect. Verify retry, no stale selection and no crash. |
| Accessibility | Exercise TalkBack, large fonts and keyboard navigation. Check map movement actions, labels, list alternatives and focus on dialog dismissal. |
| State | Rotate with a dialog open. Background the app, use `adb shell am kill PACKAGE` and resume from recents. Check persisted style and camera. |
| Upgrade | Install the first internal build, change the view, then update through the same channel. Verify data, settings, signing identity and production requests. |

Track physical-device and accessibility acceptance separately from the
emulator results.

## Local verification on 2026-12-26

With the new ID, the optimized 0.0.1 and 1.0.0 APKs and bundles passed
signature verification with one disposable test key during M7B. The
GitHub-only workflow now signs just the APK. The 1.0.0 APK reported
code 1000000, min SDK 23 and target SDK 36. APK and AAB native library checks
passed. Incorrect certificate and version inputs failed the public APK check
as expected. No production key was used.

All 36 default tests plus both optional local integration tests passed.
Debug and release lint each reported zero errors and 24 warnings about
versions, target SDK and legacy icons. The instrumentation APK compiled.
The local API 36 software emulator lacked KVM and did not finish booting
during the test window. Record the GitHub emulator run and physical-device
checks separately. The [rollout record](rollout.md) tracks later device and signing evidence.
