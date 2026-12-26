#!/usr/bin/env bash
# Sign the GitHub APK. Keep the app signing key out of the Gradle invocation.
set -euo pipefail
umask 077
cd "$(dirname "$0")/.."
out=${1:?Usage: ci/sign.sh output-directory}
: "${ANDROID_KEYSTORE:?Expected absolute keystore path}" "${ANDROID_KEY_ALIAS:?}" "${ANDROID_STORE_PASSWORD:?}" "${ANDROID_KEY_PASSWORD:?}"
tools="$ANDROID_HOME/build-tools/36.0.0"
mkdir -p "$out"
"$tools/apksigner" sign --ks "$ANDROID_KEYSTORE" --ks-key-alias "$ANDROID_KEY_ALIAS" \
    --ks-pass env:ANDROID_STORE_PASSWORD --key-pass env:ANDROID_KEY_PASSWORD \
    --out "$out/baumkataster.apk" app/build/outputs/apk/release/app-release-unsigned.apk
"$tools/apksigner" verify --verbose --print-certs "$out/baumkataster.apk"
python3 ci/check-native.py "$out/baumkataster.apk" app/build/outputs/bundle/release/app-release.aab
