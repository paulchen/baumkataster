#!/usr/bin/env bash
# Two optimized builds signed with a single disposable test key. Run on a clean emulator.
set -euo pipefail
cd "$(dirname "$0")/.."
tools="$ANDROID_HOME/build-tools/36.0.0"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
export ANDROID_KEYSTORE="$work/test.p12" ANDROID_KEY_ALIAS=test
ANDROID_STORE_PASSWORD=$(openssl rand -hex 24)
export ANDROID_STORE_PASSWORD ANDROID_KEY_PASSWORD="$ANDROID_STORE_PASSWORD"
keytool -genkeypair -keystore "$ANDROID_KEYSTORE" -storepass:env ANDROID_STORE_PASSWORD -keyalg RSA \
    -keysize 2048 -validity 2 -alias test -dname "CN=Disposable emulator check"

for code in 1 2; do
    ./gradlew :app:assembleRelease :app:bundleRelease -PregistryReleaseTag="android-v0.0.$code" \
        -PregistryReleaseUrl=https://android.rueckgr.at/baumkataster/api/v1/
    ci/sign.sh "$work/$code"
    apk="$work/$code/baumkataster.apk"
    package=$("$tools/aapt" dump badging "$apk" | sed -n "s/^package: name='\\([^']*\\)' versionCode='$code'.*/\\1/p")
    test "$package" = at.rueckgr.android.baumkataster
    if [[ $code == 1 ]]; then
        # Refuse to replace an existing installation on the selected device.
        if adb shell pm path "$package" | grep '^package:'; then
            echo "Expected a clean emulator" >&2
            exit 1
        fi
        adb install "$apk"
        adb shell pm grant "$package" android.permission.ACCESS_COARSE_LOCATION
    else
        adb install -r "$apk"
    fi
    adb shell dumpsys package "$package" > "$work/package"
    grep -F "versionCode=$code " "$work/package"
    grep -F 'android.permission.ACCESS_COARSE_LOCATION: granted=true' "$work/package"
    adb shell am start -W -n "$package/at.rueckgr.android.baumkatasterwien.MainActivity"
    python3 ci/release-smoke.py "$code"
    adb shell pidof "$package"
    adb shell dumpsys meminfo "$package"
done
